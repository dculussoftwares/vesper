package com.dculus.vesper.core.usage

import java.time.LocalDate
import kotlin.math.abs

/** Days in one report week. */
const val REPORT_WEEK_DAYS = 7

/** Both weeks need at least this many days with data before they are compared. */
const val MIN_DAYS_TO_COMPARE = 4

/** A daily average difference smaller than this many minutes is "about the same". */
const val SAME_WITHIN_MINS = 5

/** How many apps the report lists. */
const val REPORT_TOP_APPS = 3

/** Foreground time of one app on one complete day. */
data class AppDayUsage(
    val date: LocalDate,
    val pkg: String,
    val millis: Long,
)

/** This week's daily average against the week before. [mins] is always positive. */
sealed interface WeekComparison {
    data class Less(
        val mins: Int,
    ) : WeekComparison

    data class More(
        val mins: Int,
    ) : WeekComparison

    data object Same : WeekComparison
}

data class BestDay(
    val date: LocalDate,
    val mins: Int,
)

data class WeekApp(
    val pkg: String,
    /** Mean over the week's days with data. */
    val avgMins: Int,
    /** Change of that mean against the week before (negative is less); null when the weeks can't be compared. */
    val changeMins: Int?,
)

/**
 * One report week (seven complete days, [start] to [end]) against the seven days before it.
 *
 * A day "has data" when it is cached. A missing day is never counted as zero: averages are over the days that have
 * data, and [comparison] stays null unless both weeks have [MIN_DAYS_TO_COMPARE] of them. The screen-time goal is
 * always the current one, also for past weeks (earlier goals are not stored).
 */
data class WeeklyReport(
    val start: LocalDate,
    val end: LocalDate,
    val daysWithData: Int,
    val previousDaysWithData: Int,
    val avgMins: Int?,
    val previousAvgMins: Int?,
    val comparison: WeekComparison?,
    val goalMins: Int,
    /** Days of the week with data whose screen time did not exceed the goal. */
    val daysUnderGoal: Int,
    /** Consecutive days under the goal ending on [end]; a day over the goal or without data ends it. */
    val streak: Int,
    /** The day with the least screen time; the latest one on a tie. */
    val bestDay: BestDay?,
    /** Most used first. */
    val topApps: List<WeekApp>,
    val blocksFired: Int,
)

/**
 * The last day of the report week [weeksBack] weeks ago. Today is incomplete and never part of a report, so the
 * current week (0) ends yesterday; earlier weeks are the seven-day blocks ending 7, 14, ... days before today.
 */
fun reportWeekEnd(
    today: LocalDate,
    weeksBack: Int,
): LocalDate = if (weeksBack <= 0) today.minusDays(1) else today.minusDays(weeksBack.toLong() * REPORT_WEEK_DAYS)

/**
 * Pure. [history] holds the cached days (any order, any range) and [apps] the per-app time of at least the report
 * week and the week before it. [blocksFired] is counted by the caller for the report week.
 */
fun weeklyReport(
    end: LocalDate,
    history: List<DayTotals>,
    apps: List<AppDayUsage>,
    blocksFired: Int,
    goalMins: Int,
): WeeklyReport {
    val start = end.minusDays(REPORT_WEEK_DAYS - 1L)
    val previousStart = start.minusDays(REPORT_WEEK_DAYS.toLong())
    val byDate = history.associateBy { it.date }
    val week = byDate.values.filter { it.date in start..end }
    val previous = byDate.values.filter { it.date >= previousStart && it.date < start }
    val average = averageMins(week)
    val previousAverage = averageMins(previous)
    val comparable = week.size >= MIN_DAYS_TO_COMPARE && previous.size >= MIN_DAYS_TO_COMPARE
    return WeeklyReport(
        start = start,
        end = end,
        daysWithData = week.size,
        previousDaysWithData = previous.size,
        avgMins = average,
        previousAvgMins = previousAverage,
        comparison = if (comparable) compare(checkNotNull(average), checkNotNull(previousAverage)) else null,
        goalMins = goalMins,
        daysUnderGoal = week.count { it.isUnder(goalMins) },
        streak =
            generateSequence(end) { it.minusDays(1) }
                .takeWhile { byDate[it]?.isUnder(goalMins) == true }
                .count(),
        bestDay =
            week
                .minWithOrNull(compareBy<DayTotals> { it.totalMillis }.thenByDescending { it.date })
                ?.let { BestDay(it.date, millisToMins(it.totalMillis)) },
        topApps =
            topApps(
                apps,
                week.mapTo(mutableSetOf()) { it.date },
                previous.mapTo(mutableSetOf()) { it.date },
                comparable,
            ),
        blocksFired = blocksFired,
    )
}

private fun DayTotals.isUnder(goalMins: Int): Boolean = millisToMins(totalMillis) <= goalMins

private fun averageMins(days: Collection<DayTotals>): Int? =
    if (days.isEmpty()) null else millisToMins(days.sumOf { it.totalMillis } / days.size)

private fun compare(
    average: Int,
    previous: Int,
): WeekComparison {
    val diff = average - previous
    return when {
        abs(diff) < SAME_WITHIN_MINS -> WeekComparison.Same
        diff < 0 -> WeekComparison.Less(-diff)
        else -> WeekComparison.More(diff)
    }
}

private fun topApps(
    apps: List<AppDayUsage>,
    days: Set<LocalDate>,
    previousDays: Set<LocalDate>,
    comparable: Boolean,
): List<WeekApp> {
    fun totals(dates: Set<LocalDate>): Map<String, Long> =
        apps
            .filter { it.date in dates }
            .groupBy { it.pkg }
            .mapValues { (_, rows) -> rows.sumOf { it.millis } }

    val previous = totals(previousDays)
    return totals(days)
        .entries
        .filter { it.value > 0 }
        .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
        .take(REPORT_TOP_APPS)
        .map { (pkg, millis) ->
            val average = millisToMins(millis / days.size)
            WeekApp(
                pkg = pkg,
                avgMins = average,
                changeMins =
                    if (comparable) average - millisToMins((previous[pkg] ?: 0L) / previousDays.size) else null,
            )
        }
}
