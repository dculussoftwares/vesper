package com.dculus.vesper.core.blocking.evaluator

import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DayBonus
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.model.TemporaryAllowance
import com.dculus.vesper.core.model.TimeRange
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val APP = "com.example.app"
private const val DIALER = "com.example.dialer"
private const val MIN = 60_000L
private val UTC = ZoneId.of("UTC")

// 2026-01-05 is a Monday.
private fun at(
    text: String,
    zone: ZoneId = UTC,
): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)

private fun inst(
    text: String,
    zone: ZoneId = UTC,
): Instant = at(text, zone).toInstant()

private val NIGHT = Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.ALL)

private fun ctx(
    now: ZonedDateTime,
    daily: Int? = null,
    bedtime: Bedtime? = null,
    usedMs: Long = 0,
    bonuses: List<DayBonus> = emptyList(),
    pkg: String = APP,
    allowances: List<TemporaryAllowance> = emptyList(),
    allowlist: Set<String> = setOf(DIALER),
    userAllowed: Set<String> = emptySet(),
) = EvaluationContext(
    now = now,
    pkg = pkg,
    blocks = emptyList(),
    allowances = allowances,
    allowlist = allowlist,
    userAllowed = userAllowed,
    family = FamilyRules(FamilyLimits(daily, bedtime), bonuses),
    totalUsedMs = usedMs,
)

class FamilyRulesEvaluatorTest {
    private fun decide(c: EvaluationContext) = RuleEvaluator.evaluate(c)

    private fun blocked(
        reason: BlockReason,
        until: Instant,
    ) = Decision.Block(reason, null, until)

    @Test fun totalLimitBlocksFromTheExactMillisecondUntilMidnight() {
        val now = at("2026-01-05T18:00:00")
        assertEquals(Decision.Allow, decide(ctx(now, daily = 60, usedMs = 60 * MIN - 1)))
        assertEquals(
            blocked(BlockReason.TOTAL_LIMIT, inst("2026-01-06T00:00:00")),
            decide(ctx(now, daily = 60, usedMs = 60 * MIN)),
        )
    }

    @Test fun bonusCountsOnItsDayOnlyAndAddsUp() {
        val now = at("2026-01-05T18:00:00")
        val today = LocalDate.parse("2026-01-05")
        val two = listOf(DayBonus(today, 15), DayBonus(today, 30))
        assertEquals(Decision.Allow, decide(ctx(now, daily = 60, usedMs = 104 * MIN, bonuses = two)))
        assertTrue(decide(ctx(now, daily = 60, usedMs = 105 * MIN, bonuses = two)) is Decision.Block)
        val yesterday = listOf(DayBonus(today.minusDays(1), 60))
        assertTrue(decide(ctx(now, daily = 60, usedMs = 60 * MIN, bonuses = yesterday)) is Decision.Block)
    }

    @Test fun theDayOfABonusFollowsTheChildsZone() {
        // 23:30 UTC on the 5th is already the 6th in Kolkata.
        val instant = inst("2026-01-05T23:30:00")
        val bonus = listOf(DayBonus(LocalDate.parse("2026-01-05"), 60))
        val utc = ctx(instant.atZone(UTC), daily = 60, usedMs = 90 * MIN, bonuses = bonus)
        val kolkata = utc.copy(now = instant.atZone(ZoneId.of("Asia/Kolkata")))
        assertEquals(Decision.Allow, decide(utc))
        assertTrue(decide(kolkata) is Decision.Block)
    }

    @Test fun bedtimeCoversTheNightAndEndsAtItsEnd() {
        val night = blocked(BlockReason.BEDTIME, inst("2026-01-06T07:00:00"))
        assertEquals(Decision.Allow, decide(ctx(at("2026-01-05T20:59:59"), bedtime = NIGHT)))
        assertEquals(night, decide(ctx(at("2026-01-05T21:00:00"), bedtime = NIGHT)))
        assertEquals(night, decide(ctx(at("2026-01-06T06:59:59"), bedtime = NIGHT)))
        assertEquals(Decision.Allow, decide(ctx(at("2026-01-06T07:00:00"), bedtime = NIGHT)))
    }

    @Test fun bedtimeDaysAreTheDaysTheNightStarts() {
        val mondayOnly = Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.of(DayOfWeek.MONDAY))
        assertTrue(decide(ctx(at("2026-01-06T06:00:00"), bedtime = mondayOnly)) is Decision.Block)
        assertEquals(Decision.Allow, decide(ctx(at("2026-01-06T22:00:00"), bedtime = mondayOnly)))
    }

    @Test fun theLaterEndWinsBetweenBedtimeAndTheLimit() {
        val c = ctx(at("2026-01-05T22:00:00"), daily = 60, bedtime = NIGHT, usedMs = 60 * MIN)
        assertEquals(blocked(BlockReason.BEDTIME, inst("2026-01-06T07:00:00")), decide(c))
    }

    @Test fun theAlwaysOpenAppsStayOpen() {
        val c = ctx(at("2026-01-05T22:00:00"), daily = 60, bedtime = NIGHT, usedMs = 90 * MIN, pkg = DIALER)
        assertEquals(Decision.Allow, decide(c))
        assertNull(RuleEvaluator.nextEvaluationAt(c))
        assertNull(RuleEvaluator.tightestBudget(c))
    }

    @Test fun appsThePersonKeepsOpenDoNotEscapeTheParentsLimits() {
        val c = ctx(at("2026-01-05T22:00:00"), bedtime = NIGHT, userAllowed = setOf(APP))
        assertTrue(decide(c) is Decision.Block)
    }

    @Test fun anAllowanceOpensTheAppThroughBothUntilItEnds() {
        val grant = TemporaryAllowance(APP, inst("2026-01-05T22:15:00"))
        val c =
            ctx(
                at("2026-01-05T22:00:00"),
                daily = 60,
                bedtime = NIGHT,
                usedMs = 90 * MIN,
                allowances = listOf(grant),
            )
        assertEquals(Decision.Allow, decide(c))
        assertEquals(grant.until, RuleEvaluator.nextEvaluationAt(c))
        assertTrue(RuleEvaluator.usageWarnings(c).isEmpty())
        assertTrue(decide(c.copy(now = at("2026-01-05T22:15:00"))) is Decision.Block)
    }

    @Test fun wakesUpForBedtimeAndForTheEndOfTheBudget() {
        val bed = ctx(at("2026-01-05T20:00:00"), bedtime = NIGHT)
        assertEquals(inst("2026-01-05T21:00:00"), RuleEvaluator.nextEvaluationAt(bed))
        // 30 of 60 minutes left: the one-minute warning comes first.
        val budget = ctx(at("2026-01-05T12:00:00"), daily = 60, usedMs = 30 * MIN)
        assertEquals(inst("2026-01-05T12:29:00"), RuleEvaluator.nextEvaluationAt(budget))
        val spent = ctx(at("2026-01-05T12:00:00"), daily = 60, usedMs = 60 * MIN)
        assertEquals(inst("2026-01-06T00:00:00"), RuleEvaluator.nextEvaluationAt(spent))
    }

    @Test fun warnsOneMinuteAndSecondsBeforeButNeverAtHalf() {
        val now = at("2026-01-05T12:00:00")
        assertTrue(RuleEvaluator.usageWarnings(ctx(now, daily = 60, usedMs = 30 * MIN)).isEmpty())
        assertEquals(
            listOf(UsageWarning(FAMILY_TOTAL_ID, WarningKind.ONE_MIN, MIN)),
            RuleEvaluator.usageWarnings(ctx(now, daily = 60, usedMs = 59 * MIN)),
        )
        assertEquals(
            WarningKind.FINAL,
            RuleEvaluator.usageWarnings(ctx(now, daily = 60, usedMs = 60 * MIN - 3_000)).single().kind,
        )
        assertEquals(
            AppBudget(FAMILY_TOTAL_ID, 60 * MIN, 30 * MIN),
            RuleEvaluator.tightestBudget(ctx(now, daily = 60, usedMs = 30 * MIN)),
        )
    }

    @Test fun nothingSetChangesNothing() {
        val c = ctx(at("2026-01-05T22:00:00"), usedMs = 1_000 * MIN)
        assertEquals(Decision.Allow, decide(c))
        assertNull(RuleEvaluator.nextEvaluationAt(c))
    }
}
