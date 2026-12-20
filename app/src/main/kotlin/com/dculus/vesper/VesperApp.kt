package com.dculus.vesper

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.dculus.vesper.analytics.AnalyticsScheduler
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.blocking.watchdog.EngineWatchdogScheduler
import com.dculus.vesper.core.sync.AppCheckInstaller
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.PushTokenSync
import com.dculus.vesper.core.usage.UsageCacheScheduler
import com.dculus.vesper.kids.monitoring.MonitoringLauncher
import com.dculus.vesper.kids.monitoring.ParentRulesCleaner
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
    lateinit var watchdogScheduler: EngineWatchdogScheduler

    /** Child-phone mode: keeps the "Managed by" notice up while linked; a no-op on a parent's phone. */
    @Inject
    lateinit var monitoringLauncher: MonitoringLauncher

    /** Child-phone mode: finishes ending a parent's rules that the process died in the middle of. */
    @Inject
    lateinit var rulesCleaner: ParentRulesCleaner

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Kept in release builds too: the person can share it from Profile when blocking misbehaves.
        // It never leaves the phone on its own.
        BlockingLog.init(this, inRelease = true)
        appCheckInstaller.install()
        usageCacheScheduler.schedule()
        analyticsScheduler.scheduleDailySummary() // sends nothing unless sharing is on
        analyticsScheduler.scheduleUpload() // anything left from the last run
        standardEngine.sync()
        monitoringLauncher.sync()
        rulesCleaner.resume()
        // Every 15 minutes: bring the standby service back and say so when nothing can block.
        watchdogScheduler.schedule()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { pushTokenSync.run() }
    }
}
