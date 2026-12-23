package com.dculus.vesper.core.blocking.evaluator

import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.CYCLE_TOTAL_PKG
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.model.FocusSession
import com.dculus.vesper.core.model.LockedApp
import com.dculus.vesper.core.model.TemporaryAllowance
import java.time.Instant
import java.time.ZonedDateTime

/** Foreground time of one app, already clipped to the current day / clock hour. */
data class AppUsageSnapshot(
    val todayMs: Long,
    val thisHourMs: Long,
)

/** Key of a cycle state: one per (block, app), or one per block when its scope is [CycleScope.TOTAL]. */
data class CycleKey(
    val blockId: String,
    val pkg: String,
)

/** The cycle state [pkg] is counted in: its own, or the block's shared one for a total cycle. */
fun Block.cycleKey(pkg: String): CycleKey = CycleKey(id, if (cycleScope == CycleScope.TOTAL) CYCLE_TOTAL_PKG else pkg)

/**
 * Progress of a "use, then rest" cycle. [usedMs] is foreground time in the current window;
 * [lockedUntil] is set while the app is resting.
 */
data class CycleState(
    val usedMs: Long = 0,
    val lockedUntil: Instant? = null,
)

enum class BlockReason {
    BREAK,
    FOCUS,
    NOW,
    LIMIT_DAILY,
    LIMIT_HOURLY,
    CYCLE_REST,
    SCHEDULE,
    MANUAL_LOCK,
    ALL_LOCKED,
    BEDTIME,
    TOTAL_LIMIT,

    /** Not a block: the "pause before opening" screen. It gives way to every other reason. */
    PAUSE,
}

/** The id the daily total limit goes by in warnings and budgets; it is not a block. */
const val FAMILY_TOTAL_ID = "family:total"

/** How far into its budget a limit or use-then-lock block is, least to most urgent. [FINAL] is 3 s before the block. */
enum class WarningKind { HALF, ONE_MIN, FINAL }

/** [blockId] has reached [kind]; [remainingMs] is what is left of its budget. */
data class UsageWarning(
    val blockId: String,
    val kind: WarningKind,
    val remainingMs: Long,
)

/** What is left of [blockId]'s budget: [remainingMs] of [totalMs]. */
data class AppBudget(
    val blockId: String,
    val totalMs: Long,
    val remainingMs: Long,
)

sealed interface Decision {
    data object Allow : Decision

    /** [until] is null when the block has no end (manual lock). */
    data class Block(
        val reason: BlockReason,
        val blockId: String?,
        val until: Instant?,
        /** Length of the countdown of a [BlockReason.PAUSE]; null for every other reason. */
        val pauseSecs: Int? = null,
    ) : Decision
}

/** Everything the evaluator needs to decide about [pkg] at [now]. */
data class EvaluationContext(
    val now: ZonedDateTime,
    val pkg: String,
    val blocks: List<Block>,
    val lockedApps: List<LockedApp> = emptyList(),
    val breakSession: BreakSession? = null,
    val focusSession: FocusSession? = null,
    /** The parent locked every app with no end time; [allowlist] and [userAllowed] still apply. */
    val allLocked: Boolean = false,
    val allowances: List<TemporaryAllowance> = emptyList(),
    val usage: Map<String, AppUsageSnapshot> = emptyMap(),
    val cycleStates: Map<CycleKey, CycleState> = emptyMap(),
    /** Never blocked: calls, alarms, the launcher and the like. */
    val allowlist: Set<String> = emptySet(),
    /**
     * Apps the person keeps open during a break, a focus session and "lock all". A block or manual lock on the
     * app still applies, so this is not a way round a limit.
     */
    val userAllowed: Set<String> = emptySet(),
    /**
     * The parent's limits for the whole phone (a linked child only). Bedtime and the daily total spare only
     * [allowlist]; an allowance (an approved request or app bonus) opens the app through both.
     */
    val family: FamilyRules = FamilyRules(),
    /** Screen time of the whole phone today, counted as the child sees it; only needed with a daily limit. */
    val totalUsedMs: Long = 0,
    /** The person already went past the pause for this visit. It silences [BlockReason.PAUSE] and nothing else. */
    val pausePassed: Boolean = false,
)
