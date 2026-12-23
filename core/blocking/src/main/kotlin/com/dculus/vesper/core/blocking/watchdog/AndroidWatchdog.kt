package com.dculus.vesper.core.blocking.watchdog

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dculus.vesper.core.blocking.R
import com.dculus.vesper.core.blocking.engine.FamilyRulesSource
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import dagger.Binds
import dagger.Lazy
import dagger.Module
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.util.Optional
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** The same inputs the engine watches, read once from the stores. */
class RepositoryRulesSnapshot
    @Inject
    constructor(
        private val blocks: BlockRepository,
        private val lockedApps: LockedAppsRepository,
        private val breaks: BreakRepository,
        private val settings: SettingsRepository,
        private val family: Optional<FamilyRulesSource>,
    ) : RulesSnapshot {
        override suspend fun hasActiveRules(): Boolean {
            val s = settings.settings.first()
            return blocks.observeByTarget(BlockTarget.ThisPhone).first().any { it.enabled } ||
                lockedApps.observeAll().first().any { it.target == BlockTarget.ThisPhone } ||
                breaks.observe().first() != null ||
                s.focusSession != null ||
                s.allLocked ||
                (
                    family.isPresent &&
                        !family
                            .get()
                            .observe()
                            .first()
                            .limits.isEmpty
                )
        }
    }

class SharedPreferencesWatchdogStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : WatchdogStore {
        private val prefs = context.getSharedPreferences("engine_watchdog", Context.MODE_PRIVATE)

        override var lastPostedAtMillis: Long?
            get() = if (prefs.contains(KEY)) prefs.getLong(KEY, 0L) else null
            set(value) {
                prefs.edit().apply { if (value == null) remove(KEY) else putLong(KEY, value) }.apply()
            }

        private companion object {
            const val KEY = "last_posted_at"
        }
    }

/** Posts the notice on its own low-importance channel; tapping it opens the app, on the permission health list. */
class AndroidWatchdogNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : WatchdogNotifier {
        private val manager get() = context.getSystemService(NotificationManager::class.java)

        override fun post(problem: WatchdogProblem) {
            ensureChannel()
            val open =
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                    PendingIntent.getActivity(
                        context,
                        0,
                        it.putExtra(EXTRA_OPEN_HEALTH, true),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                }
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_blocking_service)
                    .setContentTitle(context.getString(R.string.watchdog_title))
                    .setContentText(context.getString(textFor(problem)))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(textFor(problem))))
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build()
            manager.notify(NOTIFICATION_ID, notification)
        }

        override fun clear() = manager.cancel(NOTIFICATION_ID)

        private fun ensureChannel() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.watchdog_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }

        companion object {
            const val CHANNEL_ID = "blocking_problem"
            const val NOTIFICATION_ID = 1003

            /** Boolean extra of the launch intent: open the screen that lists the permissions. */
            const val EXTRA_OPEN_HEALTH = "com.dculus.vesper.extra.OPEN_HEALTH"

            internal fun textFor(problem: WatchdogProblem): Int =
                when (problem) {
                    WatchdogProblem.BACKGROUND_RESTRICTED -> R.string.watchdog_text_restricted
                    WatchdogProblem.ACCESSIBILITY_STUCK -> R.string.watchdog_text_stuck
                    WatchdogProblem.NOTHING_CAN_BLOCK -> R.string.watchdog_text_nothing
                }
        }
    }

/** Runs [EngineWatchdog] on the schedule of [EngineWatchdogScheduler]; the app's [WatchdogHost] does the restart. */
@HiltWorker
class EngineWatchdogWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val watchdog: EngineWatchdog,
        private val host: WatchdogHost,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            watchdog.run(host)
            return Result.success()
        }
    }

/** Enqueues the 15-minute watchdog once; call on every app start. */
@Singleton
class EngineWatchdogScheduler
    @Inject
    constructor(
        private val workManager: Lazy<WorkManager>,
    ) {
        fun schedule() {
            // Lazy: WorkManager initialises on demand and needs the Application's field injection to be finished.
            workManager.get().enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<EngineWatchdogWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES).build(),
            )
        }

        companion object {
            const val WORK_NAME = "engine-watchdog"
            const val INTERVAL_MINUTES = 15L
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class WatchdogModule {
    @Binds
    abstract fun rules(impl: RepositoryRulesSnapshot): RulesSnapshot

    @Binds
    abstract fun store(impl: SharedPreferencesWatchdogStore): WatchdogStore

    @Binds
    abstract fun notifier(impl: AndroidWatchdogNotifier): WatchdogNotifier
}
