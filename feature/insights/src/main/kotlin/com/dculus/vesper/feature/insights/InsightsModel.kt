package com.dculus.vesper.feature.insights

import com.dculus.vesper.core.usage.AppUsageStat
import com.dculus.vesper.core.usage.DayUsageStats
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal const val HOURS_PER_DAY = 24
internal const val WEEK_DAYS = 7
internal const val TOP_APPS = 6
private const val MILLIS_PER_MINUTE = 60_000

/** The prototype's fixed chart scales (20 min per hour, 4 h per day); a busier hour or day stretches the scale. */
internal const val DAY_CHART_MIN_MAX = 20
internal const val WEEK_CHART_MIN_MAX = 240

internal enum class InsightsRange { Day, Week }

/** What the ranked list shows. [Opens] ranks by launches. */
internal enum class InsightsMetric { ScreenTime, Opens }

/** One row of the ranked list. [value] is minutes for screen time, a count otherwise. */
internal data class RankedApp(
    val rank: Int,
    val pkg: String,
    val label: String,
    val value: Int,
    /** 0..1 relative to the top app. */
    val fraction: Float,
    /** The app's total foreground time, unrounded: the bar's last-session share is measured against it. */
    val totalMillis: Long = 0,
    /** When the app last left the foreground (epoch millis), 0 when unknown or for a multi-day range. */
    val lastUsedMillis: Long = 0,
    /** Length of that last stretch in the foreground, 0 when unknown. */
    val lastSessionMillis: Long = 0,
)

private fun AppUsageStat.valueFor(metric: InsightsMetric): Int =
    when (metric) {
        // Sessions under 30 s round to 0 min but are still real use: show them as 1 min.
        InsightsMetric.ScreenTime -> if (millis > 0) maxOf(mins, 1) else 0

        InsightsMetric.Opens -> opens
    }

/** Apps sorted by [metric] (desc), ties broken by screen time then label; apps with a value of 0 are dropped. */
internal fun rankApps(
    apps: List<AppUsageStat>,
    metric: InsightsMetric,
    labelOf: (String) -> String,
): List<RankedApp> {
    val ranked =
        apps
            .map { it to it.valueFor(metric) }
            .filter { (_, value) -> value > 0 }
            .sortedWith(
                compareByDescending<Pair<AppUsageStat, Int>> { it.second }
                    .thenByDescending { it.first.millis }
                    .thenBy { labelOf(it.first.pkg).lowercase() },
            )
    val top = ranked.firstOrNull()?.second ?: return emptyList()
    return ranked.mapIndexed { i, (app, value) ->
        RankedApp(
            rank = i + 1,
            pkg = app.pkg,
            label = labelOf(app.pkg),
            value = value,
            fraction = value.toFloat() / top,
            totalMillis = app.millis,
            lastUsedMillis = app.lastUsedMillis,
            lastSessionMillis = app.lastSessionMillis,
        )
    }
}

/** Everything the content composables draw for one day or week. */
internal data class InsightsDay(
    val range: InsightsRange,
    /** Screen time in minutes: the day's total, or the daily average of the week. */
    val heroMins: Int,
    /** Bar values in minutes: 24 hours, or 7 days ending today. */
    val values: List<Int>,
    val chartMax: Int,
    /** Average, shown in the chip, in the unit of [values]: minutes per hour (day) or per day (week). */
    val average: Float,
    val highlightIndex: Int?,
    /** Week: the weekday letters. Day: empty, the screen draws its hour labels from resources. */
    val axisLabels: List<String>,
    val apps: List<RankedApp>,
)

/** A session length in whole minutes, at least 1: a few seconds of use is still use. */
internal fun sessionMinutes(millis: Long): Int = maxOf(1, Math.round(millis.toFloat() / MILLIS_PER_MINUTE))

/** Share of an app's day (0..1) that its last session makes up; 0 off the Day screen-time list or when unknown. */
internal fun recentShare(
    app: RankedApp,
    metric: InsightsMetric,
    range: InsightsRange,
): Float {
    val applies = metric == InsightsMetric.ScreenTime && range == InsightsRange.Day
    if (!applies || app.totalMillis <= 0 || app.lastSessionMillis <= 0) return 0f
    return (app.lastSessionMillis.toFloat() / app.totalMillis).coerceIn(0f, 1f)
}

internal fun dayHeroParts(mins: Int): Pair<String, String> =
    (mins / 60).toString() to (mins % 60).toString().padStart(2, '0')

/** One day: hourly minutes, average per hour = total / 24, the current hour highlighted when it is today. */
internal fun buildDay(
    stats: DayUsageStats,
    metric: InsightsMetric,
    currentHour: Int?,
    labelOf: (String) -> String,
): InsightsDay {
    val values = stats.hourlyMins
    return InsightsDay(
        range = InsightsRange.Day,
        heroMins = stats.totalMins,
        values = values,
        chartMax = maxOf(DAY_CHART_MIN_MAX, values.maxOrNull() ?: 0),
        average = stats.totalMins.toFloat() / HOURS_PER_DAY,
        highlightIndex = currentHour,
        axisLabels = emptyList(),
        apps = rankApps(stats.apps, metric, labelOf).take(TOP_APPS),
    )
}

/** Sums the apps of several days into one list (screen time, opens, unlock starts). */
internal fun aggregateApps(days: List<DayUsageStats?>): List<AppUsageStat> =
    days
        .filterNotNull()
        .flatMap { it.apps }
        .groupBy { it.pkg }
        .map { (pkg, list) ->
            val latest = list.maxBy { it.lastUsedMillis }
            AppUsageStat(
                pkg = pkg,
                millis = list.sumOf { it.millis },
                opens = list.sumOf { it.opens },
                firstAfterUnlock = list.sumOf { it.firstAfterUnlock },
                lastUsedMillis = latest.lastUsedMillis,
                lastSessionMillis = latest.lastSessionMillis,
            )
        }

/**
 * Seven days, oldest first ([days] has [WEEK_DAYS] entries, null for days not cached): bar = the day's minutes,
 * hero and average line = the mean of the days that have data (a missing day is not a day without screen time),
 * apps = 7-day totals. [endsToday] highlights the last bar.
 */
internal fun buildWeek(
    days: List<DayUsageStats?>,
    metric: InsightsMetric,
    axisLabels: List<String>,
    endsToday: Boolean = true,
    labelOf: (String) -> String,
): InsightsDay {
    val values = days.map { it?.totalMins ?: 0 }
    val counted = days.count { !it.hasNoData() }
    val average = values.sum().toFloat() / maxOf(counted, 1)
    return InsightsDay(
        range = InsightsRange.Week,
        heroMins = Math.round(average),
        values = values,
        chartMax = maxOf(WEEK_CHART_MIN_MAX, values.maxOrNull() ?: 0),
        average = average,
        highlightIndex = if (endsToday) days.lastIndex else null,
        axisLabels = axisLabels,
        apps = rankApps(aggregateApps(days), metric, labelOf).take(TOP_APPS),
    )
}

/** Narrow weekday letters of the 7 days ending [today] ("M T W T F S S" starts at the right weekday). */
internal fun weekAxisLabels(
    today: LocalDate,
    locale: Locale = Locale.getDefault(),
): List<String> =
    (WEEK_DAYS - 1 downTo 0).map { today.minusDays(it.toLong()).dayOfWeek.getDisplayName(TextStyle.NARROW, locale) }

/** A day with nothing recorded gets the empty state instead of zeros everywhere. */
internal fun DayUsageStats?.hasNoData(): Boolean = this == null || (totalMillis <= 0L && unlocks <= 0 && apps.isEmpty())
