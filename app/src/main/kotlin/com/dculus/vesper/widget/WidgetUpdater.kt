package com.dculus.vesper.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import dagger.Lazy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** The launcher side of the widget, behind an interface so tests need no widget host. */
interface WidgetHost {
    /** Whether any widget is on a home screen. */
    fun isPlaced(): Boolean

    /** Draws every placed widget again. */
    suspend fun redraw()
}

class GlanceWidgetHost
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : WidgetHost {
        override fun isPlaced(): Boolean =
            context
                .getSystemService(AppWidgetManager::class.java)
                ?.getAppWidgetIds(ComponentName(context, VesperWidgetReceiver::class.java))
                ?.isNotEmpty() == true

        override suspend fun redraw() = VesperWidget().updateAll(context)
    }

/**
 * Keeps the widget about right: after a change of the blocks, the goal or a break, when the app is left, when a
 * break runs out and every [PERIOD_MINS] minutes. No exact alarms. Does nothing while no widget is placed.
 */
@Singleton
class WidgetUpdater
    @Inject
    constructor(
        private val host: WidgetHost,
        private val loader: WidgetStateLoader,
        private val blocks: BlockRepository,
        private val breaks: BreakRepository,
        private val settings: SettingsRepository,
        private val workManager: Lazy<WorkManager>,
        private val clock: Clock,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Follows what changes inside the app. Call once, at app start. */
        fun start() {
            scope.launch {
                combine(
                    blocks.observeByTarget(BlockTarget.ThisPhone),
                    breaks.observe(),
                    settings.screenTimeGoalMins,
                ) { blockList, session, goal -> Triple(blockList, session, goal) }
                    .collectLatest { refresh() }
            }
        }

        /** [refresh] without waiting, for callers that have no coroutine. */
        fun requestRefresh() {
            scope.launch { refresh() }
        }

        suspend fun refresh() {
            try {
                if (!host.isPlaced()) return
                val state = loader.load()
                host.redraw()
                schedulePeriodic()
                state.breakEndsAt?.let { end -> scheduleAt(Duration.between(clock.instant(), end)) }
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // A widget that is a bit old is better than a crash.
                Timber.w(e, "Widget refresh failed")
            }
        }

        /** Idempotent. */
        fun schedulePeriodic() {
            workManager.get().enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WidgetRefreshWorker>(PERIOD_MINS, TimeUnit.MINUTES).build(),
            )
        }

        /** The last widget is gone. */
        fun cancel() {
            workManager.get().cancelUniqueWork(PERIODIC_WORK)
            workManager.get().cancelUniqueWork(BREAK_END_WORK)
        }

        /** One refresh when the running break is over, so "Break until" goes away. Not exact. */
        private fun scheduleAt(delay: Duration) {
            workManager.get().enqueueUniqueWork(
                BREAK_END_WORK,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(delay).build(),
            )
        }

        internal companion object {
            const val PERIODIC_WORK = "widget-refresh"
            const val BREAK_END_WORK = "widget-break-end"
            const val PERIOD_MINS = 30L
        }
    }

@HiltWorker
class WidgetRefreshWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val updater: WidgetUpdater,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            updater.refresh()
            return Result.success()
        }
    }
