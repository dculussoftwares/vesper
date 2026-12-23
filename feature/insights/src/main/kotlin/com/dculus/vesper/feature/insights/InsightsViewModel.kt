package com.dculus.vesper.feature.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.usage.DayUsageStats
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageRepository
import com.dculus.vesper.core.usage.WeeklyReport
import com.dculus.vesper.core.usage.WeeklyReports
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

internal data class InsightsUiState(
    val range: InsightsRange = InsightsRange.Day,
    val dayOffset: Int = 0,
    /** 0 is the last 7 days, -1 the seven before them, and so on. */
    val weekOffset: Int = 0,
    /** Day range: the day shown. Week range: the last day of the chart. */
    val date: LocalDate,
    val metric: InsightsMetric = InsightsMetric.ScreenTime,
    val loading: Boolean = true,
    /** Null when the day (or the whole week) has no data (empty state). */
    val day: InsightsDay? = null,
    /** The "Unlocks" and "Blocked" tiles always show today. */
    val unlocksToday: Int = 0,
    val blockedToday: Int = 0,
    /** The report card; null in the Day range. */
    val week: WeekSummary? = null,
    val weeklyNotification: Boolean = false,
) {
    val canStepBack: Boolean
        get() = if (range == InsightsRange.Day) canStepBack(dayOffset) else canStepBackWeek(weekOffset)
    val canStepForward: Boolean
        get() = canStepForward(if (range == InsightsRange.Day) dayOffset else weekOffset)
}

/** The weekly report with the names of the apps it lists. */
internal data class WeekSummary(
    val report: WeeklyReport,
    val appLabels: Map<String, String>,
)

/** The usage a screen state is built from: one entry for a day, [WEEK_DAYS] (oldest first, today last) for a week. */
private data class Source(
    val range: InsightsRange,
    val offset: Int,
    val date: LocalDate,
    val days: List<DayUsageStats?>,
    val report: WeeklyReport? = null,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class InsightsViewModel
    @Inject
    constructor(
        private val usage: UsageRepository,
        installedApps: InstalledAppsRepository,
        private val clock: Clock,
        private val reports: WeeklyReports,
        private val settings: SettingsRepository,
        private val summaryStore: WeeklySummaryStore,
        private val summaryScheduler: WeeklySummaryScheduler,
        requests: InsightsRequests,
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        private val range = MutableStateFlow(InsightsRange.Day)
        private val dayOffset = MutableStateFlow(0)
        private val weekOffset = MutableStateFlow(0)
        private val metric = MutableStateFlow(InsightsMetric.ScreenTime)

        private fun today(): LocalDate = clock.instant().atZone(ZoneId.systemDefault()).toLocalDate()

        private val labels: Flow<Map<String, String>> =
            installedApps
                .observeLaunchableApps()
                .map { apps -> apps.associate { it.pkg to it.label } }
                .onStart { emit(emptyMap()) }

        /** The local date, re-read every minute so a screen left open follows midnight. */
        private val localDate: Flow<LocalDate> =
            flow {
                while (true) {
                    emit(today())
                    delay(DATE_POLL_MILLIS)
                }
            }.distinctUntilChanged()

        private val source: Flow<Source> =
            combine(range, dayOffset, weekOffset, localDate) { range, day, week, now ->
                Triple(range, if (range == InsightsRange.Day) day else week, now)
            }.distinctUntilChanged()
                .flatMapLatest { (range, offset, now) ->
                    when (range) {
                        InsightsRange.Day -> daySource(offset, now)
                        InsightsRange.Week -> weekSource(offset, now)
                    }
                }

        private fun daySource(
            offset: Int,
            now: LocalDate,
        ): Flow<Source> {
            val date = now.plusDays(offset.toLong())
            val one: Flow<DayUsageStats?> = if (offset == 0) usage.today() else usage.day(date)
            return one.map { Source(InsightsRange.Day, offset, date, listOf(it)) }
        }

        private fun weekSource(
            offset: Int,
            now: LocalDate,
        ): Flow<Source> {
            val end = now.plusDays(offset.toLong() * WEEK_DAYS)
            val days =
                (WEEK_DAYS - 1 downTo 0).map { ago ->
                    val date = end.minusDays(ago.toLong())
                    if (date == now) usage.today() else usage.day(date)
                }
            val report = settings.screenTimeGoalMins.flatMapLatest { reports.observe(now, -offset, it) }
            return combine(combine(days) { it.toList() }, report) { week, summary ->
                Source(InsightsRange.Week, offset, end, week, summary)
            }
        }

        init {
            // Fills the cache of past days (no-op without usage access, skips days already cached).
            viewModelScope.launch {
                try {
                    usage.backfill()
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    // Best effort: a failed backfill must not crash the screen; the cache worker retries later.
                    Timber.w(e, "Insights backfill failed")
                }
            }
            viewModelScope.launch {
                // Puts the job back if it went missing (cleared storage, a failed enqueue); no-op when it's there.
                if (summaryStore.enabled.first()) summaryScheduler.schedule()
            }
            viewModelScope.launch {
                // A tapped weekly notification: show the week it talks about.
                requests.week.filter { it }.collect {
                    weekOffset.value = 0
                    range.value = InsightsRange.Week
                    requests.consumed()
                }
            }
        }

        private val content: Flow<InsightsUiState> =
            combine(
                source,
                metric,
                labels,
                usage.today().map { it.unlocks }.onStart { emit(0) },
                usage.blockedToday().onStart { emit(0) },
            ) { src, metric, names, unlocks, blocked ->
                val labelOf = { pkg: String -> names[pkg] ?: pkg.substringAfterLast('.') }
                val day =
                    when {
                        src.days.all { it.hasNoData() } -> {
                            null
                        }

                        src.range == InsightsRange.Day -> {
                            buildDay(
                                stats = checkNotNull(src.days.single()),
                                metric = metric,
                                currentHour = if (src.offset == 0) now().hour else null,
                                labelOf = labelOf,
                            )
                        }

                        else -> {
                            buildWeek(src.days, metric, weekAxisLabels(src.date), src.offset == 0, labelOf)
                        }
                    }
                val isDay = src.range == InsightsRange.Day
                InsightsUiState(
                    range = src.range,
                    dayOffset = if (isDay) src.offset else dayOffset.value,
                    weekOffset = if (isDay) weekOffset.value else src.offset,
                    date = src.date,
                    metric = metric,
                    loading = false,
                    day = day,
                    unlocksToday = unlocks,
                    blockedToday = blocked,
                    week =
                        src.report?.let { report ->
                            WeekSummary(report, report.topApps.associate { it.pkg to labelOf(it.pkg) })
                        },
                )
            }

        val state: StateFlow<InsightsUiState> =
            combine(content, summaryStore.enabled.onStart { emit(false) }) { state, weekly ->
                state.copy(weeklyNotification = weekly)
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                InsightsUiState(date = today()),
            )

        private fun now() = clock.instant().atZone(ZoneId.systemDefault())

        fun selectRange(value: InsightsRange) {
            if (range.value !=
                value
            ) {
                analytics.track(AnalyticsEvents.INSIGHTS_RANGE, mapOf(AnalyticsEvents.Props.RANGE to value))
            }
            range.value = value
        }

        fun previousDay() = dayOffset.update { if (canStepBack(it)) it - 1 else it }

        fun nextDay() = dayOffset.update { if (canStepForward(it)) it + 1 else it }

        fun previousWeek() = weekOffset.update { if (canStepBackWeek(it)) it - 1 else it }

        fun nextWeek() = weekOffset.update { if (canStepForward(it)) it + 1 else it }

        fun setWeeklyNotification(on: Boolean) {
            viewModelScope.launch {
                summaryStore.setEnabled(on)
                if (on) summaryScheduler.schedule() else summaryScheduler.cancel()
            }
        }

        fun selectMetric(value: InsightsMetric) {
            metric.value = value
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
            const val DATE_POLL_MILLIS = 60_000L
        }
    }
