package com.dculus.vesper.core.blocking

import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForegroundSeederTest {
    private val now = 10_000_000L
    private val clock =
        object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?): Clock = this

            override fun instant(): Instant = Instant.ofEpochMilli(now)
        }
    private val events = mutableListOf<ResumeEvent>()
    private var denied = false
    private val reader =
        object : ResumeEventReader {
            override fun resumedSince(
                fromMillis: Long,
                toMillis: Long,
            ): List<ResumeEvent> {
                if (denied) throw SecurityException("no access")
                return events.filter { it.timeMillis in fromMillis until toMillis }
            }
        }

    private fun seeder(screenOn: Boolean = true) = ForegroundSeeder(reader, { flowOf(screenOn) }, clock)

    @Test fun theNewestResumeOfTheLastMinutesIsTheForegroundApp() =
        runTest {
            events += ResumeEvent("old.app", "A", now - 5 * 60_000)
            events += ResumeEvent("open.app", "B", now - 60_000)
            events += ResumeEvent("ancient.app", "C", now - 20 * 60_000)
            assertEquals("open.app", seeder().latestResume()?.pkg)
        }

    @Test fun nothingRecentMeansNothingToSeed() =
        runTest {
            events += ResumeEvent("ancient.app", "C", now - 20 * 60_000)
            assertNull(seeder().latestResume())
        }

    @Test fun aSleepingScreenSeedsNothing() =
        runTest {
            events += ResumeEvent("open.app", "B", now - 1_000)
            assertNull(seeder(screenOn = false).latestResume())
        }

    @Test fun withoutUsageAccessThereIsNothingToSeed() =
        runTest {
            denied = true
            assertNull(seeder().latestResume())
        }
}
