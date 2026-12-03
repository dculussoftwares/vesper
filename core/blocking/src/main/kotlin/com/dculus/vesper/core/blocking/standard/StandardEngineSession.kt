package com.dculus.vesper.core.blocking.standard

import com.dculus.vesper.core.blocking.BlockingLog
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
        /** The newest owner handed out by [claim]: only it may start the session or take it over. */
        private var newest = 0L

        /** The owner of the running session, or null while it is stopped. */
        private var owner: Long? = null

        /** A new owner token for a run that hosts the session; every earlier token stops counting as current. */
        @Synchronized
        fun claim(): Long = ++newest

        /**
         * Starts polling if the mode is [EngineMode.STANDARD] and makes [owner] the session's owner, taking it over
         * from an earlier owner if it already runs. A token older than the newest [claim] (a replaced run) does
         * nothing, so it can never take the session back. Returns whether the session runs for [owner].
         */
        @Synchronized
        fun start(owner: Long): Boolean {
            if (owner == newest) {
                if (this.owner == null && arbiter.mode.value == EngineMode.STANDARD) {
                    // A foreground app from before the session started must not be trusted.
                    tracker.onScreenOff()
                    lifecycle.acquire(EngineLifecycle.Owner.STANDARD)
                    source.start(onAccessLost = { arbiter.refresh() })
                    this.owner = owner
                    BlockingLog.log("Session", "started")
                } else if (this.owner != null) {
                    this.owner = owner
                }
            }
            return this.owner == owner
        }

        /** Stops the session, only if [owner] still owns it: a replaced run never stops its replacement's session. */
        @Synchronized
        fun stop(owner: Long) {
            if (this.owner != owner) return
            this.owner = null
            BlockingLog.log("Session", "stopped")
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
