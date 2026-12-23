package com.dculus.vesper.feature.insights

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.Lazy
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

internal val SUMMARY_AT: LocalTime = LocalTime.of(8, 0)

/** Time from [now] to the next Monday at [SUMMARY_AT]; a week when it is exactly then. */
internal fun delayUntilMondayMorning(now: ZonedDateTime): Duration {
    var next = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).with(SUMMARY_AT)
    if (!next.isAfter(now)) next = next.plusWeeks(1)
    return Duration.between(now, next)
}

/**
 * One job per Monday: each run books the next one. A periodic job would drift away from the morning, and would not
 * follow a time-zone or daylight-saving change.
 */
internal interface WeeklySummaryScheduler {
    /** Books next Monday unless a job is already waiting. */
    fun schedule()

    /** Called by the running job to book the one after it. */
    fun scheduleNext()

    fun cancel()
}

internal class WorkWeeklySummaryScheduler
    @Inject
    constructor(
        private val workManager: Lazy<WorkManager>,
        private val clock: Clock,
    ) : WeeklySummaryScheduler {
        internal var zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }

        override fun schedule() = enqueue(ExistingWorkPolicy.KEEP)

        override fun scheduleNext() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)

        override fun cancel() {
            workManager.get().cancelUniqueWork(WORK_NAME)
        }

        private fun enqueue(policy: ExistingWorkPolicy) {
            workManager.get().enqueueUniqueWork(
                WORK_NAME,
                policy,
                OneTimeWorkRequestBuilder<WeeklySummaryWorker>()
                    .setInitialDelay(delayUntilMondayMorning(clock.instant().atZone(zoneProvider())))
                    .build(),
            )
        }

        companion object {
            const val WORK_NAME = "weekly-summary"
        }
    }
