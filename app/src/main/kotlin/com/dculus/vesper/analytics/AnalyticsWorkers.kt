package com.dculus.vesper.analytics

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsBuckets
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import com.dculus.vesper.core.data.db.BlockEventDao
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.usage.UsageRepository
import com.dculus.vesper.role.RoleStore
import com.dculus.vesper.role.isChild
import dagger.Lazy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Sends the queued events when there is a network. */
@HiltWorker
class AnalyticsUploadWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val queue: EventQueue,
        private val sender: EventSender,
        private val analytics: OpenPanelAnalytics,
        private val roles: RoleStore,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result =
            try {
                // A child's phone sends nothing, not even what was queued while it was a parent's: that waits.
                if (roles.isChild) return Result.success()
                analytics.finishRevocation()
                val done = AnalyticsUploader.flush(queue) { body -> analytics.sendIfAllowed(body, sender) }
                if (done) Result.success() else Result.retry()
            } catch (
                @Suppress("SwallowedException") e: IOException,
            ) {
                // The queue file could not be changed: try again later rather than send the same batch twice.
                Result.retry()
            }
    }

/**
 * Once a day, while sharing is on: the previous day's screen time and unlocks (rounded), how many times blocks
 * stopped an app, the top apps by minutes and the most-blocked apps. This feeds the yearly "time we lose" email.
 */
@HiltWorker
class DailySummaryWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val store: AnalyticsStore,
        private val analytics: Analytics,
        private val usage: UsageRepository,
        private val blockEvents: BlockEventDao,
        private val blocks: BlockRepository,
        private val settings: SettingsRepository,
        private val clock: Clock,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val zone = ZoneId.systemDefault()
            val yesterday = LocalDate.now(clock.withZone(zone)).minusDays(1)
            val due =
                store.consent.first() == AnalyticsConsent.GRANTED &&
                    (store.lastSummaryDay() ?: Long.MIN_VALUE) < yesterday.toEpochDay()
            if (due) {
                // Marked only once the day was read, so a failed read is tried again on the next run.
                summarise(yesterday, zone)
                store.setLastSummaryDay(yesterday.toEpochDay())
            }
            return Result.success()
        }

        private suspend fun summarise(
            yesterday: LocalDate,
            zone: ZoneId,
        ) {
            val day = usage.day(yesterday).first()
            val fired =
                blockEvents
                    .observeBetween(
                        yesterday.atStartOfDay(zone).toInstant(),
                        yesterday.plusDays(1).atStartOfDay(zone).toInstant(),
                    ).first()
            val goal = settings.screenTimeGoalMins.first()
            val activeBlocks = blocks.observeByTarget(BlockTarget.ThisPhone).first().count { it.enabled }
            val summary = dailySummary(day?.totalMins, day?.unlocks, fired.size, activeBlocks, goal)
            analytics.track(AnalyticsEvents.DAILY_SUMMARY, summary)
            day?.apps?.take(TOP_APPS)?.forEachIndexed { i, app ->
                analytics.track(
                    AnalyticsEvents.APP_USAGE_DAILY,
                    mapOf(
                        Props.PACKAGE to app.pkg,
                        Props.MINUTES to AnalyticsBuckets.nearest5(app.mins.toLong()),
                        Props.RANK to i + 1,
                    ),
                )
            }
            fired
                .groupingBy { it.pkg }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(TOP_APPS)
                .forEach { (pkg, count) ->
                    analytics.track(
                        AnalyticsEvents.BLOCKED_APP_DAILY,
                        mapOf(Props.PACKAGE to pkg, Props.COUNT to AnalyticsBuckets.count(count)),
                    )
                }
        }

        private companion object {
            const val TOP_APPS = 5
        }
    }

/** The `daily_summary` properties. Screen time and unlocks are left out when usage access gave no data. */
internal fun dailySummary(
    screenTimeMins: Int?,
    unlocks: Int?,
    blocksFired: Int,
    activeBlocks: Int,
    goalMins: Int,
): Map<String, Any?> =
    mapOf(
        Props.SCREEN_TIME_MINUTES to screenTimeMins?.let { AnalyticsBuckets.nearest5(it.toLong()) },
        Props.UNLOCKS to unlocks?.let { AnalyticsBuckets.nearest5(it.toLong()) },
        Props.BLOCKS_FIRED to AnalyticsBuckets.count(blocksFired),
        Props.ACTIVE_BLOCKS to AnalyticsBuckets.count(activeBlocks),
        Props.GOAL_MET to screenTimeMins?.let { it <= goalMins },
    )

/** Enqueues the two workers. */
@Singleton
class AnalyticsScheduler
    @Inject
    constructor(
        private val workManager: Lazy<WorkManager>,
    ) {
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Sends soon (batched: events that arrive within [UPLOAD_DELAY] go together). */
        fun scheduleUpload() {
            workManager.get().enqueueUniqueWork(
                UPLOAD_WORK,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<AnalyticsUploadWorker>()
                    .setConstraints(network)
                    .setInitialDelay(UPLOAD_DELAY)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(1))
                    .build(),
            )
        }

        /** Idempotent; call on every app start. */
        fun scheduleDailySummary() {
            workManager.get().enqueueUniquePeriodicWork(
                SUMMARY_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DailySummaryWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .setInitialDelay(Duration.ofHours(1))
                    .build(),
            )
        }

        private companion object {
            const val UPLOAD_WORK = "analytics-upload"
            const val SUMMARY_WORK = "analytics-daily-summary"
            val UPLOAD_DELAY: Duration = Duration.ofSeconds(30)
        }
    }
