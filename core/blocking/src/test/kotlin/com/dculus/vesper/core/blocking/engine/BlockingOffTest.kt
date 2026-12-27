package com.dculus.vesper.core.blocking.engine

import app.cash.turbine.test
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.TestClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Duration
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BlockingOffTest {
    private val permissions = FakePermissionsRepository().apply { revokeAll() }
    private val locked = FakeLockedAppsRepository()
    private val clock = TestClock()
    private val breaks = FakeBreakRepository(clock)
    private val off = observeBlockingOff(permissions, FakeBlockRepository(), locked, breaks, clock)

    @Test
    fun followsLocksAndPermissions() =
        runTest {
            off.test {
                assertFalse(awaitItem())
                locked.lock("a", BlockTarget.ThisPhone)
                assertTrue(awaitItem())
                permissions.grantAll()
                assertFalse(awaitItem())
            }
        }

    @Test
    fun aBreakCountsOnlyUntilItEnds() =
        runTest {
            off.test {
                assertFalse(awaitItem())
                breaks.start(5)
                assertTrue(awaitItem())
                advanceTimeBy(5 * 60_000L)
                runCurrent()
                assertFalse(awaitItem())
            }
        }

    @Test
    fun aBreakThatIsAlreadyOverDoesNotCount() =
        runTest {
            breaks.start(5)
            clock.advance(Duration.ofMinutes(6))
            off.test { assertFalse(awaitItem()) }
        }
}
