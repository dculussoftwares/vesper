package com.dculus.vesper.core.blocking.standard

import com.dculus.vesper.core.blocking.ForegroundAppTracker
import com.dculus.vesper.core.blocking.engine.EngineLifecycle
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The standard engine while it runs: keeps the [EngineLifecycle] owner and the [UsageEventsForegroundSource] polling.
 * Hosted by a foreground service that keeps the process alive: [BlockingService] in the phone app, the monitoring
 * service in the Kids app (through [StandardEngineHost]).
 */
@Singleton
class StandardEngineSession
    @Inject
    internal constructor(
        private val lifecycle: EngineLifecycle,
        private val arbiter: EngineModeArbiter,
        private val source: UsageEventsForegroundSource,
        private val tracker: ForegroundAppTracker,
    ) {
        private var running = false

        /** Starts polling if the mode is [EngineMode.STANDARD]; returns whether the session runs. */
        @Synchronized
        fun start(): Boolean {
            if (!running && arbiter.mode.value == EngineMode.STANDARD) {
                running = true
                // A foreground app from before the session started must not be trusted.
                tracker.onScreenOff()
                lifecycle.acquire(EngineLifecycle.Owner.STANDARD)
                source.start(onAccessLost = { arbiter.refresh() })
            }
            return running
        }

        @Synchronized
        fun stop() {
            if (!running) return
            running = false
            source.stop()
            lifecycle.release(EngineLifecycle.Owner.STANDARD)
        }
    }

/**
 * A service of the app that runs the standard engine instead of [BlockingService]: the Kids app's always-on monitoring
 * service. Optional: when the app binds none, the engine runs in [BlockingService] where that is declared.
 */
fun interface StandardEngineHost {
    /** Makes sure the hosting service is running; it starts the [StandardEngineSession] itself. */
    fun start()
}
