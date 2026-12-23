package com.dculus.vesper.core.blocking.watchdog

import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** Why blocking cannot work right now although the person has rules. */
enum class WatchdogProblem {
    /** Battery use is "Restricted": Android stops everything of the app in the background. */
    BACKGROUND_RESTRICTED,

    /** Accessibility is on in Settings but its service is dead, and no other source can take over. */
    ACCESSIBILITY_STUCK,

    /** No source can see the foreground app: Accessibility is off and Usage access or Display over apps is missing. */
    NOTHING_CAN_BLOCK,
}

/**
 * Pure decision: the problem to tell the person about, or null when there is nothing to enforce or something can
 * block. A restricted background wins: nothing runs, whatever the mode says.
 */
fun watchdogProblem(
    hasActiveRules: Boolean,
    mode: EngineMode,
    accessibilityStuck: Boolean,
    backgroundRestricted: Boolean,
): WatchdogProblem? =
    when {
        !hasActiveRules -> null
        backgroundRestricted -> WatchdogProblem.BACKGROUND_RESTRICTED
        mode != EngineMode.OFF -> null
        accessibilityStuck -> WatchdogProblem.ACCESSIBILITY_STUCK
        else -> WatchdogProblem.NOTHING_CAN_BLOCK
    }

/** Pure: at most one watchdog notification per [intervalMillis]. A clock set back counts as long ago. */
fun shouldPostWatchdogNotice(
    lastPostedAtMillis: Long?,
    nowMillis: Long,
    intervalMillis: Long = WATCHDOG_NOTICE_INTERVAL_MS,
): Boolean =
    lastPostedAtMillis == null || nowMillis < lastPostedAtMillis || nowMillis - lastPostedAtMillis >= intervalMillis

const val WATCHDOG_NOTICE_INTERVAL_MS = 6 * 60 * 60 * 1_000L

/** Whether there is anything for the engine to enforce (a block, a locked app, a break or a focus session). */
fun interface RulesSnapshot {
    suspend fun hasActiveRules(): Boolean
}

/** The one-per-six-hours "blocking is not working" notice. */
interface WatchdogNotifier {
    fun post(problem: WatchdogProblem)

    fun clear()
}

/** When the notice was last posted; kept across runs and restarts so the interval holds. */
interface WatchdogStore {
    var lastPostedAtMillis: Long?
}

/** What the app hosting the engine does to bring it back, and whether this app tells the person itself. */
interface WatchdogHost {
    /** The Kids app already alerts the parent when blocking stops, so it only restarts; the phone app also notifies. */
    val notifiesPerson: Boolean

    /** Starts the standard engine's service (phone) or the monitoring service (Kids), best effort. */
    fun restart()

    /** Periodic upkeep the host has no other place for; runs on every check, so it limits its own rate. */
    suspend fun housekeeping() = Unit
}

/**
 * The periodic check behind `EngineWatchdogWorker` (every 15 minutes): re-reads the engine mode, restarts what the
 * host can restart and, in the phone app, posts one low-noise notice when there are rules but nothing can block.
 * The notice is removed as soon as blocking works again.
 */
@Singleton
class EngineWatchdog
    @Inject
    internal constructor(
        private val arbiter: EngineModeArbiter,
        private val permissions: PermissionsRepository,
        private val rules: RulesSnapshot,
        private val notifier: WatchdogNotifier,
        private val store: WatchdogStore,
        private val clock: Clock,
    ) {
        suspend fun run(host: WatchdogHost): WatchdogProblem? {
            arbiter.refresh()
            host.restart()
            val mode = arbiter.refresh()
            val p = permissions.current()
            val problem = watchdogProblem(rules.hasActiveRules(), mode, p.accessibilityStuck, p.backgroundRestricted)
            BlockingLog.log("Watchdog", "mode $mode, problem $problem")
            if (host.notifiesPerson) report(problem)
            host.housekeeping()
            return problem
        }

        private fun report(problem: WatchdogProblem?) {
            if (problem == null) {
                notifier.clear()
                return
            }
            val now = clock.millis()
            if (shouldPostWatchdogNotice(store.lastPostedAtMillis, now)) {
                notifier.post(problem)
                store.lastPostedAtMillis = now
            }
        }
    }
