package com.dculus.vesper.analytics

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.preferencesDataStore
import com.dculus.vesper.BuildConfig
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsBuckets
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.FirebaseAvailability
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale
import javax.inject.Singleton

private val Context.analyticsDataStore by preferencesDataStore(name = "analytics")

@Module
@InstallIn(SingletonComponent::class)
object AnalyticsModule {
    @Provides
    @Singleton
    fun store(
        @ApplicationContext context: Context,
    ): AnalyticsStore = AnalyticsStore(context.analyticsDataStore)

    @Provides
    @Singleton
    fun queue(
        @ApplicationContext context: Context,
    ): EventQueue = EventQueue(File(context.noBackupFilesDir, "analytics/queue.jsonl"))

    @Provides
    @Singleton
    fun sender(): EventSender =
        if (BuildConfig.ANALYTICS_UPLOAD) {
            OpenPanelSender(
                endpoint = OpenPanelSender.ENDPOINT,
                clientId = OpenPanelSender.ANDROID_CLIENT_ID,
                userAgent = "Vesper/${BuildConfig.VERSION_NAME} (Linux; Android ${Build.VERSION.RELEASE})",
            )
        } else {
            // Debug builds keep the dashboards clean: events are logged, not sent
            // (build with -Pvesper.analytics.debugUpload=true to send).
            EventSender { body ->
                Timber.d("analytics (not sent): %s", body)
                SendResult.DONE
            }
        }

    /** Off in debug builds, like the OpenPanel upload, and in builds without `google-services.json`. */
    @Provides
    @Singleton
    fun google(
        @ApplicationContext context: Context,
        firebase: FirebaseAvailability,
    ): GoogleAnalytics =
        if (BuildConfig.ANALYTICS_UPLOAD &&
            firebase.isConfigured
        ) {
            FirebaseGoogleAnalytics(context)
        } else {
            NoGoogleAnalytics
        }

    @Provides
    @Singleton
    @Suppress("LongParameterList") // everything the client needs, wired once
    fun openPanel(
        @ApplicationContext context: Context,
        store: AnalyticsStore,
        queue: EventQueue,
        scheduler: AnalyticsScheduler,
        auth: AuthRepository,
        linked: LinkedDevicesRepository,
        clock: Clock,
        google: GoogleAnalytics,
        crashes: CrashRecords,
    ): OpenPanelAnalytics {
        val firstInstall = runCatching { packageInfo(context).firstInstallTime }.getOrDefault(0L)
        val installSource = installSource(context)
        return OpenPanelAnalytics(
            store = store,
            queue = queue,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            clock = clock,
            osVersion = Build.VERSION.RELEASE,
            superProperties = {
                mapOf(
                    Props.APP_VERSION to BuildConfig.VERSION_NAME,
                    Props.VERSION_CODE to BuildConfig.VERSION_CODE,
                    Props.ANDROID_API to Build.VERSION.SDK_INT,
                    Props.LANGUAGE to Locale.getDefault().language,
                    Props.INSTALL_SOURCE to installSource,
                    Props.DAYS_SINCE_INSTALL to
                        AnalyticsBuckets.days(
                            Duration.between(Instant.ofEpochMilli(firstInstall), clock.instant()).toDays(),
                        ),
                    Props.SIGNED_IN to (auth.currentUser.first() != null),
                    Props.LINKED_PHONES to AnalyticsBuckets.count(linked.observeAll().first().size),
                )
            },
            scheduleUpload = scheduler::scheduleUpload,
            google = google,
            crashes = crashes,
        )
    }

    @Provides
    fun analytics(impl: OpenPanelAnalytics): Analytics = impl

    @Provides
    fun consent(impl: OpenPanelAnalytics): AnalyticsConsentController = impl

    private fun packageInfo(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0)

    /** "play", "other" (another store or a sideload) or "unknown". Only the store's name, never the device's apps. */
    private fun installSource(context: Context): String {
        val installer =
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getInstallerPackageName(context.packageName)
                }
            }.getOrNull()
        return when (installer) {
            null -> "unknown"
            "com.android.vending" -> "play"
            else -> "other"
        }
    }
}

/** Crash reports: the second producer of events for the same queue. */
@Module
@InstallIn(SingletonComponent::class)
object CrashReportModule {
    @Provides
    @Singleton
    fun crashRecords(
        @ApplicationContext context: Context,
    ): CrashRecords = CrashRecords.of(context, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

    @Provides
    @Singleton
    fun exitHistory(
        @ApplicationContext context: Context,
    ): ExitHistory =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            SystemExitHistory(context, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        } else {
            NoExitHistory
        }

    @Provides
    @Singleton
    fun crashReporter(
        records: CrashRecords,
        exits: ExitHistory,
        store: AnalyticsStore,
        analytics: OpenPanelAnalytics,
        clock: Clock,
    ): CrashReporter = CrashReporter(records, exits, store, analytics, clock)
}
