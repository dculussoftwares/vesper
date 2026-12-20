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
import com.dculus.vesper.role.RoleGatedAnalytics
import com.dculus.vesper.role.RoleStore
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

    @Provides
    @Singleton
    fun openPanel(
        @ApplicationContext context: Context,
        store: AnalyticsStore,
        queue: EventQueue,
        scheduler: AnalyticsScheduler,
        auth: AuthRepository,
        linked: LinkedDevicesRepository,
        clock: Clock,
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
        )
    }

    @Provides
    @Singleton
    fun gated(
        impl: OpenPanelAnalytics,
        roles: RoleStore,
    ): RoleGatedAnalytics = RoleGatedAnalytics(impl, impl, roles)

    @Provides
    fun analytics(impl: RoleGatedAnalytics): Analytics = impl

    @Provides
    fun consent(impl: RoleGatedAnalytics): AnalyticsConsentController = impl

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
