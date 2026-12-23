package com.dculus.vesper.widget

import com.dculus.vesper.core.blocking.engine.AppUsageProvider
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageAccess
import com.dculus.vesper.core.usage.UsageRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads what the widget shows. [state] holds the last reading: a widget that is already composed follows it, so a
 * refresh reaches it without starting over.
 */
@Singleton
class WidgetStateLoader
    @Inject
    constructor(
        private val usage: UsageRepository,
        private val usageAccess: UsageAccess,
        private val appUsage: AppUsageProvider,
        private val blocks: BlockRepository,
        private val breaks: BreakRepository,
        private val settings: SettingsRepository,
        private val installedApps: InstalledAppsRepository,
        private val clock: Clock,
    ) {
        private val mutex = Mutex()
        private val latest = MutableStateFlow<WidgetState?>(null)

        internal val state: StateFlow<WidgetState?> = latest.asStateFlow()

        internal suspend fun load(): WidgetState =
            mutex.withLock {
                // The injected clock is UTC: days and hours are the phone's local ones.
                val now = ZonedDateTime.ofInstant(clock.instant(), ZoneId.systemDefault())
                val all = blocks.observeByTarget(BlockTarget.ThisPhone).first()
                val screenTime = screenTime()
                val pkgs = if (screenTime == null) emptySet() else limitsToday(all, now).flatMap { it.apps }.toSet()
                widgetState(
                    WidgetInputs(
                        now = now,
                        screenTime = screenTime,
                        blocks = all,
                        usage = if (pkgs.isEmpty()) emptyMap() else appUsage.usage(pkgs, now),
                        appLabels = if (pkgs.isEmpty()) emptyMap() else appLabels(),
                        breakSession = breaks.observe().first(),
                    ),
                ).also { latest.value = it }
            }

        private suspend fun appLabels(): Map<String, String> =
            installedApps.observeLaunchableApps().first().associate { it.pkg to it.label }

        private suspend fun screenTime(): ScreenTimeUi? {
            if (!usageAccess.isGranted()) return null
            return try {
                ScreenTimeUi(usage.today().first().totalMins, settings.screenTimeGoalMins.first())
            } catch (
                @Suppress("SwallowedException") e: SecurityException,
            ) {
                // Access was taken away while reading.
                null
            }
        }
    }
