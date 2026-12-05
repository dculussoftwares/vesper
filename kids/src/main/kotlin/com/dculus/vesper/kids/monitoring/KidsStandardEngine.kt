package com.dculus.vesper.kids.monitoring

import com.dculus.vesper.core.blocking.engine.AccessibilityStaleMonitor
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import com.dculus.vesper.core.blocking.standard.StandardEngineHost
import com.dculus.vesper.core.blocking.standard.StandardEngineSession
import com.dculus.vesper.core.blocking.watchdog.WatchdogHost
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** How often the engine mode is read again: Android has no callback for Usage access or "Display over other apps". */
internal const val MODE_REFRESH_MILLIS = 5_000L

/**
 * The standard engine on a child's phone (Usage access + Display over other apps, no Accessibility), hosted by
 * [MonitoringService], which is already a foreground service for as long as a parent is linked. Accessibility wins
 * whenever it is on, exactly as in the phone app.
 */
class KidsStandardEngine
    @Inject
    internal constructor(
        private val arbiter: EngineModeArbiter,
        private val session: StandardEngineSession,
        private val staleMonitor: AccessibilityStaleMonitor,
    ) {
        /**
         * Runs until cancelled: the session follows the mode, and stops when this does. Each run owns the session it
         * started, so a cancelled run finishing late cannot stop the session of the run that replaced it.
         */
        suspend fun run() {
            val owner = session.claim()
            try {
                coroutineScope {
                    launch {
                        while (true) {
                            arbiter.refresh()
                            delay(MODE_REFRESH_MILLIS)
                        }
                    }
                    // A frozen accessibility service hands over to the standard engine through the shared arbiter.
                    launch { staleMonitor.run() }
                    arbiter.mode.collect { follow(it, owner) }
                }
            } finally {
                session.stop(owner)
            }
        }

        private fun follow(
            mode: EngineMode,
            owner: Long,
        ) {
            if (mode == EngineMode.STANDARD) session.start(owner) else session.stop(owner)
        }
    }

/** Restarts the monitoring service for the watchdog; the parent is alerted by the permission watcher, not here. */
internal class KidsWatchdogHost
    @Inject
    constructor(
        private val launcher: MonitoringLauncher,
    ) : WatchdogHost {
        override val notifiesPerson: Boolean = false

        override fun restart() = launcher.sync()
    }

/** The standard engine's host here is the monitoring service: starting it (again) is a [MonitoringLauncher.sync]. */
internal class MonitoringStandardHost
    @Inject
    constructor(
        private val launcher: MonitoringLauncher,
    ) : StandardEngineHost {
        override fun start() = launcher.sync()
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class KidsStandardEngineModule {
    @Binds
    abstract fun host(impl: MonitoringStandardHost): StandardEngineHost

    @Binds
    abstract fun watchdogHost(impl: KidsWatchdogHost): WatchdogHost
}
