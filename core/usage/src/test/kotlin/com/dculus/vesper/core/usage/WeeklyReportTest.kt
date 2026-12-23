package com.dculus.vesper.core.usage

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeeklyReportTest {
    private val today = LocalDate.of(2026, 3, 10)
    private val end = today.minusDays(1)

    private fun day(
        ago: Int,
        mins: Int,
    ) = DayTotals(today.minusDays(ago.toLong()), mins * 60_000L, opens = 0, unlocks = 0)

    private fun app(
        ago: Int,
        pkg: String,
        mins: Int,
    ) = AppDayUsage(today.minusDays(ago.toLong()), pkg, mins * 60_000L)

    private fun report(
        history: List<DayTotals>,
        apps: List<AppDayUsage> = emptyList(),
        goal: Int = 180,
        weekEnd: LocalDate = end,
        blocks: Int = 0,
    ) = weeklyReport(weekEnd, history, apps, blocks, goal)

    private fun weeks(
        now: Int,
        before: Int,
    ) = (1..7).map { day(it, now) } + (8..14).map { day(it, before) }

    @Test
    fun `current week ends yesterday, earlier weeks are seven-day blocks`() {
        assertEquals(end, reportWeekEnd(today, 0))
        assertEquals(today.minusDays(7), reportWeekEnd(today, 1))
        assertEquals(today.minusDays(84), reportWeekEnd(today, 12))
        val report = report(emptyList())
        assertEquals(today.minusDays(7), report.start)
        assertEquals(end, report.end)
    }

    @Test
    fun `less, more and about the same compare the daily averages`() {
        assertEquals(WeekComparison.Less(130), report(weeks(now = 100, before = 230)).comparison)
        assertEquals(WeekComparison.More(30), report(weeks(now = 130, before = 100)).comparison)
        assertEquals(WeekComparison.Same, report(weeks(now = 104, before = 100)).comparison)
        assertEquals(WeekComparison.More(5), report(weeks(now = 105, before = 100)).comparison)
        assertEquals(WeekComparison.Less(5), report(weeks(now = 95, before = 100)).comparison)
    }

    @Test
    fun `today and older weeks do not count`() {
        val report = report(weeks(now = 60, before = 120) + day(0, 900) + day(15, 900))
        assertEquals(60, report.avgMins)
        assertEquals(120, report.previousAvgMins)
    }

    @Test
    fun `missing days are not zeros`() {
        val history = (1..4).map { day(it, 200) } + (8..11).map { day(it, 100) }
        val report = report(history)
        assertEquals(4, report.daysWithData)
        assertEquals(200, report.avgMins)
        assertEquals(WeekComparison.More(100), report.comparison)
    }

    @Test
    fun `too few days in either week gives no comparison`() {
        // Three quiet days against a full week must not read as an improvement.
        val thin = report((1..3).map { day(it, 10) } + (8..14).map { day(it, 300) })
        assertNull(thin.comparison)
        assertEquals(10, thin.avgMins)
        assertNull(report((1..7).map { day(it, 10) } + (8..10).map { day(it, 300) }).comparison)
    }

    @Test
    fun `no data at all`() {
        val report = report(emptyList())
        assertNull(report.avgMins)
        assertNull(report.previousAvgMins)
        assertNull(report.comparison)
        assertNull(report.bestDay)
        assertEquals(0, report.streak)
        assertEquals(0, report.daysUnderGoal)
        assertTrue(report.topApps.isEmpty())
    }

    @Test
    fun `days under goal include the goal itself and only count days with data`() {
        val report = report(listOf(day(1, 180), day(2, 181), day(3, 20)))
        assertEquals(2, report.daysUnderGoal)
    }

    @Test
    fun `streak runs back past the week and stops at an over-goal day`() {
        val history = (1..10).map { day(it, 100) } + day(11, 400) + day(12, 100)
        assertEquals(10, report(history).streak)
    }

    @Test
    fun `streak stops at a missing day and is zero when yesterday is over or missing`() {
        assertEquals(2, report(listOf(day(1, 100), day(2, 100), day(4, 100))).streak)
        assertEquals(0, report(listOf(day(1, 500), day(2, 100))).streak)
        assertEquals(0, report(listOf(day(2, 100))).streak)
    }

    @Test
    fun `the goal passed in is applied to past weeks`() {
        val history = (7..13).map { day(it, 100) }
        val past = report(history, goal = 90, weekEnd = reportWeekEnd(today, 1))
        assertEquals(0, past.daysUnderGoal)
        assertEquals(90, past.goalMins)
        assertEquals(7, report(history, goal = 100, weekEnd = reportWeekEnd(today, 1)).streak)
    }

    @Test
    fun `best day is the lightest, the latest on a tie`() {
        val report = report(listOf(day(1, 90), day(2, 30), day(3, 30), day(8, 1)))
        assertEquals(BestDay(today.minusDays(2), 30), report.bestDay)
    }

    @Test
    fun `top three apps with their change in daily average`() {
        val apps =
            (1..7).flatMap { listOf(app(it, "a", 60), app(it, "b", 30), app(it, "c", 20), app(it, "d", 10)) } +
                (8..14).flatMap { listOf(app(it, "a", 90), app(it, "c", 20)) } +
                app(0, "d", 900)
        val report = report(weeks(now = 120, before = 110), apps, blocks = 12)
        assertEquals(
            listOf(WeekApp("a", 60, -30), WeekApp("b", 30, 30), WeekApp("c", 20, 0)),
            report.topApps,
        )
        assertEquals(12, report.blocksFired)
    }

    @Test
    fun `app changes are unknown when the weeks cannot be compared`() {
        val report = report((1..7).map { day(it, 60) }, (1..7).map { app(it, "a", 60) })
        assertEquals(listOf(WeekApp("a", 60, null)), report.topApps)
    }
}
