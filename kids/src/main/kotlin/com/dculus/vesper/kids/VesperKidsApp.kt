package com.dculus.vesper.kids

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.watchdog.EngineWatchdogScheduler
import com.dculus.vesper.core.sync.AppCheckInstaller
import com.dculus.vesper.kids.monitoring.MonitoringLauncher
import com.dculus.vesper.kids.monitoring.ParentRulesCleaner
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class VesperKidsApp :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var appCheckInstaller: AppCheckInstaller

    @Inject
    lateinit var monitoringLauncher: MonitoringLauncher

    @Inject
    internal lateinit var rulesCleaner: ParentRulesCleaner

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var watchdogScheduler: EngineWatchdogScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Kept in release builds too: the child (or parent) can share it from Home when blocking misbehaves.
        // It never leaves the phone on its own.
        BlockingLog.init(this, inRelease = true)
        appCheckInstaller.install()
        // No-op until a parent is linked; afterwards keeps the "Managed by" notification up.
        monitoringLauncher.sync()
        // An unlink the process died in the middle of must still end the parent's rules.
        rulesCleaner.resume()
        // Every 15 minutes: restart the monitoring service if the system stopped it.
        watchdogScheduler.schedule()
    }
}
