package com.dculus.vesper

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.dculus.vesper.analytics.AnalyticsScheduler
import com.dculus.vesper.analytics.CrashRecords
import com.dculus.vesper.analytics.CrashReporter
import com.dculus.vesper.analytics.OpenPanelAnalytics
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.blocking.watchdog.EngineWatchdogScheduler
import com.dculus.vesper.core.sync.AppCheckInstaller
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.PushTokenSync
import com.dculus.vesper.core.usage.UsageCacheScheduler
import com.dculus.vesper.widget.WidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class VesperApp :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var appCheckInstaller: AppCheckInstaller

    /** Injected so the repository exists from app start: it restores the session and repairs a missing profile. */
    @Inject
    lateinit var authRepository: AuthRepository

    /** Keeps the signed-in parent's FCM token registered, where `notifyParent` finds it (M8-05). */
    @Inject
    lateinit var pushTokenSync: PushTokenSync

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var usageCacheScheduler: UsageCacheScheduler

    @Inject
    lateinit var standardEngine: StandardEngineStarter

    @Inject
    lateinit var analyticsScheduler: AnalyticsScheduler

    @Inject
    lateinit var analytics: OpenPanelAnalytics

    @Inject
    lateinit var crashReporter: CrashReporter

    @Inject
    lateinit var watchdogScheduler: EngineWatchdogScheduler

    @Inject
    lateinit var widgetUpdater: WidgetUpdater

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        // First, so a crash while the app is being put together is caught too. Writes only while sharing is on.
        CrashRecords.of(this, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE).install()
        super.onCreate()
        // Kept in release builds too: the person can share it from Profile when blocking misbehaves.
        // It never leaves the phone on its own.
        BlockingLog.init(this, inRelease = true)
        appCheckInstaller.install()
        usageCacheScheduler.schedule()
        analyticsScheduler.scheduleDailySummary() // sends nothing unless sharing is on
        analyticsScheduler.scheduleUpload() // anything left from the last run
        standardEngine.sync()
        // Every 15 minutes: bring the standby service back and say so when nothing can block.
        watchdogScheduler.schedule()
        widgetUpdater.start() // does nothing while no widget is placed
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            analytics.syncConsent() // Google and crash recording are on only while sharing is on
            crashReporter.report()
        }
        scope.launch { pushTokenSync.run() }
    }
}
