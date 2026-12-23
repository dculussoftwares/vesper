package com.dculus.vesper.feature.insights

import android.app.NotificationManager
import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.usage.DayTotals
import com.dculus.vesper.core.usage.DayUsageStats
import com.dculus.vesper.core.usage.UsageAverages
import com.dculus.vesper.core.usage.UsageRepository
import com.dculus.vesper.core.usage.reportWeekEnd
import com.dculus.vesper.core.usage.weeklyReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

private class NoUsage : UsageRepository {
    var backfills = 0

    override fun today(): Flow<DayUsageStats> = emptyFlow()

    override fun requestRefresh() = Unit

    override fun day(date: LocalDate): Flow<DayUsageStats?> = emptyFlow()

    override fun averages(): Flow<UsageAverages> = emptyFlow()

    override fun blockedToday(): Flow<Int> = emptyFlow()

    override suspend fun backfill() {
        backfills++
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeeklySummaryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))

    // Midday, so the local date is the same in any test machine's zone.
    private val monday = Instant.parse("2026-12-21T12:00:00Z")
    private val store = FakeStore(on = true)
    private val scheduler = FakeScheduler()
    private val usage = NoUsage()

    private fun reports(
        thisWeek: Int,
        lastWeek: Int,
        days: Int = 7,
    ) = FakeReports { today, weeksBack, goal ->
        val history =
            (1..days).map { DayTotals(today.minusDays(it.toLong()), thisWeek * 60_000L, 0, 0) } +
                (8..14).map { DayTotals(today.minusDays(it.toLong()), lastWeek * 60_000L, 0, 0) }
        weeklyReport(reportWeekEnd(today, weeksBack), history, emptyList(), 0, goal)
    }

    private fun run(
        reports: FakeReports,
        now: Instant = monday,
    ): ListenableWorker.Result {
        val factory =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker =
                    WeeklySummaryWorker(
                        appContext,
                        workerParameters,
                        store,
                        scheduler,
                        AndroidWeeklySummaryNotifier(appContext),
                        usage,
                        reports,
                        FakeSettingsRepository(),
                        Clock.fixed(now, ZoneOffset.UTC),
                    )
            }
        return runBlocking {
            TestListenableWorkerBuilder<WeeklySummaryWorker>(context).setWorkerFactory(factory).build().doWork()
        }
    }

    private fun title() =
        notifications.allNotifications
            .singleOrNull()
            ?.extras
            ?.getCharSequence("android.title")
            ?.toString()

    @Test
    fun `monday posts the comparison once and books the next week`() {
        assertEquals(ListenableWorker.Result.success(), run(reports(thisWeek = 100, lastWeek = 230)))
        assertEquals("Your week: 2h 10m less than last week", title())
        assertEquals(1, usage.backfills)
        assertEquals(1, scheduler.booked)

        run(reports(thisWeek = 100, lastWeek = 230))
        assertEquals(1, usage.backfills)
        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun `nothing is posted without enough data, on another day or when switched off`() {
        run(reports(thisWeek = 1, lastWeek = 300, days = 3))
        assertNull(title())
        assertNull(store.posted)

        run(reports(thisWeek = 100, lastWeek = 230), now = monday.plusSeconds(86_400))
        assertNull(title())
        assertEquals(2, scheduler.booked)

        store.enabled.value = false
        run(reports(thisWeek = 100, lastWeek = 230))
        assertNull(title())
        assertEquals(2, scheduler.booked)
    }

    @Test
    fun `nothing is posted when notifications are off`() {
        notifications.setNotificationsEnabled(false)
        run(reports(thisWeek = 100, lastWeek = 230))
        assertNull(title())
        assertNull(store.posted)
    }

    @Test
    fun `the job is due next monday at eight`() {
        fun hours(text: String) = delayUntilMondayMorning(ZonedDateTime.parse(text)).toHours()

        assertEquals(1, hours("2026-12-21T07:00:00Z"))
        assertEquals(168, hours("2026-12-21T08:00:00Z"))
        assertEquals(12, hours("2026-12-20T20:00:00Z"))
    }
}
