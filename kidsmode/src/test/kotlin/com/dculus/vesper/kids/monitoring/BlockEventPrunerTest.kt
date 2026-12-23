package com.dculus.vesper.kids.monitoring

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.data.db.BlockEventDao
import com.dculus.vesper.core.data.db.BlockEventEntity
import com.dculus.vesper.core.testing.TestClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockEventPrunerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = TestClock(Instant.parse("2026-12-24T06:00:00Z"), zone)

    /** 90 complete days before 24 December: local midnight of 25 September. */
    private val cutoff = Instant.parse("2026-09-24T18:30:00Z")

    private val events = mutableListOf<Instant>()
    private var deletes = 0
    private var failing = false
    private val dao =
        object : BlockEventDao {
            override suspend fun insert(event: BlockEventEntity): Long = error("unused")

            override fun observeCountBetween(
                from: Instant,
                to: Instant,
            ): Flow<Int> = emptyFlow()

            override fun observeBetween(
                from: Instant,
                to: Instant,
            ): Flow<List<BlockEventEntity>> = emptyFlow()

            override suspend fun deleteBefore(at: Instant) {
                check(!failing)
                deletes++
                events.removeAll { it < at }
            }
        }

    private fun pruner() = BlockEventPruner(context, dao, clock)

    @Test fun dropsOnlyEventsOlderThanTheHistory() =
        runTest {
            events += listOf(cutoff.minusMillis(1), cutoff, clock.instant())
            val kept = listOf(cutoff, clock.instant())
            pruner().pruneIfDue()
            assertEquals(kept, events)
        }

    @Test fun prunesOnceADayAcrossRestarts() =
        runTest {
            pruner().pruneIfDue()
            clock.advance(Duration.ofHours(1))
            pruner().pruneIfDue()
            assertEquals(1, deletes)
            clock.advance(Duration.ofDays(1))
            pruner().pruneIfDue()
            assertEquals(2, deletes)
        }

    @Test fun triesAgainAfterAFailedDelete() =
        runTest {
            failing = true
            assertFailsWith<IllegalStateException> { pruner().pruneIfDue() }
            failing = false
            pruner().pruneIfDue()
            assertEquals(1, deletes)
        }
}
