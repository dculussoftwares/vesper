package com.dculus.vesper.core.blocking.engine

import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.standard.ActiveRules
import com.dculus.vesper.core.blocking.standard.InteractiveScreen
import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Catches an accessibility service that is bound but frozen (some phones stop delivering its events while the
 * process lives). While Accessibility is the source, the screen is on and there are rules, it reads the newest
 * Usage Stats resume event every [CHECK_MS]; when that is more than [ACCESSIBILITY_STALE_AFTER_MS] newer than the
 * service's last sign of life it marks the service stale, and the arbiter hands over to the standard engine. Any
 * accessibility event clears the flag again (`EngineHealthMonitor.onAccessibilityEvent`). Without Usage access the
 * check is skipped. It also re-reads the engine mode on every tick: Android has no callback for permission changes.
 *
 * Run by whichever service keeps the process alive: `BlockingService` (phone app) or the Kids monitoring service.
 */
@Singleton
class AccessibilityStaleMonitor
    @Inject
    internal constructor(
        private val reader: ResumeEventReader,
        private val health: EngineHealthMonitor,
        private val arbiter: EngineModeArbiter,
        private val rules: ActiveRules,
        private val screen: InteractiveScreen,
        private val clock: Clock,
    ) {
        @Volatile private var screenOn = false

        @Volatile private var screenOnAt = 0L

        /** Runs until cancelled. */
        suspend fun run() =
            coroutineScope {
                launch {
                    screen.interactive().collect { onScreen(it) }
                }
                while (true) {
                    delay(CHECK_MS)
                    arbiter.refresh()
                    checkOnce()
                }
            }

        internal fun onScreen(
            on: Boolean,
            atMillis: Long = clock.millis(),
        ) {
            screenOn = on
            if (on) screenOnAt = atMillis
        }

        internal fun checkOnce() {
            val seen = seenAtWhenChecking() ?: return
            val newest = newestResume(clock.millis())
            // Nothing could have been reported while the screen was off, so only count from when it came on.
            if (isAccessibilityStale(maxOf(seen, screenOnAt), newest?.timeMillis)) {
                BlockingLog.log("Stale", "accessibility silent since $seen, but ${newest?.pkg} came up")
                health.markAccessibilityStale()
                arbiter.refresh()
            }
        }

        /** When the service last showed life, or null when there is nothing to check now. */
        private fun seenAtWhenChecking(): Long? =
            if (arbiter.mode.value != EngineMode.ACCESSIBILITY || !screenOn || !rules.hasActiveRules.value) {
                null
            } else {
                health.health.value.accessibilitySeenAt
                    ?.toEpochMilli()
            }

        /** The newest app that came to the front in the last [LOOKBACK_MS]; null too without Usage access. */
        private fun newestResume(now: Long): ResumeEvent? =
            try {
                reader.resumedSince(now - LOOKBACK_MS, now).lastOrNull()
            } catch (e: SecurityException) {
                BlockingLog.log("Stale", "no usage access, check skipped: ${e.message}")
                null
            }

        companion object {
            const val CHECK_MS = 10_000L
            const val LOOKBACK_MS = 60_000L
        }
    }
