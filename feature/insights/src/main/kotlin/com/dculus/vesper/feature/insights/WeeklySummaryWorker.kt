package com.dculus.vesper.feature.insights

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.usage.UsageRepository
import com.dculus.vesper.core.usage.WeeklyReports
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

/**
 * Monday morning: posts last week against the week before, when the switch is on and both weeks have enough data.
 * A run that lands on another day (the phone was off on Monday) posts nothing.
 */
@HiltWorker
internal class WeeklySummaryWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val store: WeeklySummaryStore,
        private val scheduler: WeeklySummaryScheduler,
        private val notifier: WeeklySummaryNotifier,
        private val usage: UsageRepository,
        private val reports: WeeklyReports,
        private val settings: SettingsRepository,
        private val clock: Clock,
    ) : CoroutineWorker(context, params) {
        @Suppress("TooGenericExceptionCaught")
        override suspend fun doWork(): Result {
            // Switched off: book nothing more.
            if (!store.enabled.first()) return Result.success()
            val retry =
                try {
                    post(LocalDate.now(clock.withZone(ZoneId.systemDefault())))
                    false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Weekly summary failed (attempt %d)", runAttemptCount + 1)
                    runAttemptCount < MAX_ATTEMPTS
                }
            if (!retry) scheduler.scheduleNext()
            return if (retry) Result.retry() else Result.success()
        }

        private suspend fun post(today: LocalDate) {
            if (today.dayOfWeek != DayOfWeek.MONDAY || store.lastPosted() == today) return
            // Sunday may not be cached yet.
            usage.backfill()
            val report = reports.observe(today, 0, settings.screenTimeGoalMins.first()).first()
            if (notifier.notify(report)) store.setLastPosted(today)
        }

        private companion object {
            const val MAX_ATTEMPTS = 3
        }
    }
