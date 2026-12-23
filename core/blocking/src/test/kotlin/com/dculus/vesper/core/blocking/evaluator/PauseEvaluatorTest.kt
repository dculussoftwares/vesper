package com.dculus.vesper.core.blocking.evaluator

import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.model.FocusSession
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.LockedApp
import com.dculus.vesper.core.model.TemporaryAllowance
import com.dculus.vesper.core.model.TimeRange
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val APP = "com.social"

/** Tuesday 10:00Z. */
private val NOW: Instant = Instant.parse("2023-11-14T10:00:00Z")

class PauseEvaluatorTest {
    private fun block(
        id: String,
        type: BlockType,
        pauseSecs: Int? = 10.takeIf { type == BlockType.PAUSE },
        days: DaysOfWeek = DaysOfWeek.ALL,
    ) = Block(
        id = id,
        target = BlockTarget.ThisPhone,
        type = type,
        name = id,
        apps = setOf(APP),
        limitMins = 30.takeIf { type == BlockType.LIMIT },
        period = LimitPeriod.DAILY.takeIf { type == BlockType.LIMIT },
        useMins = 10.takeIf { type == BlockType.CYCLE },
        restMins = 30.takeIf { type == BlockType.CYCLE },
        range = TimeRange.parse("09:00–17:00").takeIf { type == BlockType.SCHEDULE },
        durationMins = 60.takeIf { type == BlockType.NOW },
        startedAt = NOW.takeIf { type == BlockType.NOW },
        days = days,
        enabled = true,
        createdAt = NOW,
        source = BlockSource.MANUAL,
        pauseSecs = pauseSecs,
    )

    private val pause = block("pause", BlockType.PAUSE)

    private fun ctx(vararg blocks: Block) =
        EvaluationContext(now = NOW.atZone(ZoneOffset.UTC), pkg = APP, blocks = blocks.toList())

    private fun reason(ctx: EvaluationContext) = (RuleEvaluator.evaluate(ctx) as? Decision.Block)?.reason

    /** Every real block, each as the only one besides the pause. */
    private fun realBlocks(): Map<BlockReason, EvaluationContext> {
        val used = mapOf(APP to AppUsageSnapshot(todayMs = 31 * 60_000L, thisHourMs = 0))
        val resting = mapOf(CycleKey("cycle", APP) to CycleState(lockedUntil = NOW.plusSeconds(600)))
        val end = NOW.plusSeconds(600)
        return mapOf(
            BlockReason.NOW to ctx(pause, block("now", BlockType.NOW)),
            BlockReason.SCHEDULE to ctx(pause, block("sched", BlockType.SCHEDULE)),
            BlockReason.LIMIT_DAILY to ctx(pause, block("limit", BlockType.LIMIT)).copy(usage = used),
            BlockReason.CYCLE_REST to ctx(pause, block("cycle", BlockType.CYCLE)).copy(cycleStates = resting),
            BlockReason.BREAK to ctx(pause).copy(breakSession = BreakSession(NOW, end, 10)),
            BlockReason.FOCUS to ctx(pause).copy(focusSession = FocusSession(NOW, end, 10)),
            BlockReason.MANUAL_LOCK to
                ctx(pause).copy(lockedApps = listOf(LockedApp(APP, BlockTarget.ThisPhone, NOW))),
            BlockReason.ALL_LOCKED to ctx(pause).copy(allLocked = true),
            BlockReason.BEDTIME to
                ctx(pause).copy(
                    family =
                        FamilyRules(
                            FamilyLimits(bedtime = Bedtime(TimeRange.parse("09:00–17:00"), DaysOfWeek.ALL)),
                        ),
                ),
            BlockReason.TOTAL_LIMIT to
                ctx(pause).copy(family = FamilyRules(FamilyLimits(dailyMins = 30)), totalUsedMs = 31 * 60_000L),
        )
    }

    @Test fun aPauseAsksWithItsSecondsAndNoEnd() {
        assertEquals(
            Decision.Block(BlockReason.PAUSE, "pause", null, 10),
            RuleEvaluator.evaluate(ctx(pause)),
        )
    }

    @Test fun everyRealBlockWinsOverThePause() {
        realBlocks().forEach { (expected, context) -> assertEquals(expected, reason(context)) }
    }

    @Test fun aPassSilencesOnlyThePause() {
        assertEquals(Decision.Allow, RuleEvaluator.evaluate(ctx(pause).copy(pausePassed = true)))
        realBlocks().forEach { (expected, context) ->
            assertEquals(expected, reason(context.copy(pausePassed = true)))
        }
    }

    @Test fun allowedAppsAreNeverPaused() {
        assertNull(reason(ctx(pause).copy(userAllowed = setOf(APP))))
        assertNull(reason(ctx(pause).copy(allowlist = setOf(APP))))
        val allowance = TemporaryAllowance(APP, NOW.plusSeconds(60))
        assertNull(reason(ctx(pause).copy(allowances = listOf(allowance))))
    }

    @Test fun onlyOnItsDaysAndWhileSwitchedOn() {
        assertNull(reason(ctx(pause.copy(days = DaysOfWeek.WEEKENDS))))
        assertNull(reason(ctx(pause.copy(enabled = false))))
        assertNull(reason(ctx(pause.copy(apps = setOf("com.other")))))
    }

    @Test fun theLongestPauseIsTheOneShown() {
        val long = block("long", BlockType.PAUSE, pauseSecs = 30)
        assertEquals(30, (RuleEvaluator.evaluate(ctx(pause, long)) as Decision.Block).pauseSecs)
    }

    @Test fun aPauseIsAskedAgainAtMidnightAndHasNoBudget() {
        assertEquals(Instant.parse("2023-11-15T00:00:00Z"), RuleEvaluator.nextEvaluationAt(ctx(pause)))
        assertNull(RuleEvaluator.tightestBudget(ctx(pause)))
        assertEquals(emptyList(), RuleEvaluator.usageWarnings(ctx(pause)))
    }
}
