package com.dculus.vesper.core.blocking

import com.dculus.vesper.core.blocking.standard.InteractiveScreen
import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Clock
import javax.inject.Inject

/**
 * Finds the app that was already in front when the accessibility service connected (after a reboot, an update or the
 * user switching it on): the newest Usage Stats resume event of the last [LOOKBACK_MS], only while the screen is on
 * and Usage access is granted. The service feeds it to the tracker so that app is blocked right away instead of at
 * the next app switch.
 */
class ForegroundSeeder
    @Inject
    internal constructor(
        private val reader: ResumeEventReader,
        private val screen: InteractiveScreen,
        private val clock: Clock,
    ) {
        /** The newest resume event, or null when there is none, the screen is off or Usage access is missing. */
        suspend fun latestResume(): ResumeEvent? {
            if (!screen.interactive().first()) return null
            val now = clock.millis()
            return try {
                withContext(Dispatchers.IO) { reader.resumedSince(now - LOOKBACK_MS, now).lastOrNull() }
            } catch (e: SecurityException) {
                BlockingLog.log("Seed", "no usage access: ${e.message}")
                null
            }
        }

        companion object {
            const val LOOKBACK_MS = 10 * 60 * 1_000L
        }
    }
