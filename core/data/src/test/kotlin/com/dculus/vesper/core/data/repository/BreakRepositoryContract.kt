package com.dculus.vesper.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import app.cash.turbine.test
import com.dculus.vesper.core.data.settings.DataStoreBreakRepository
import com.dculus.vesper.core.data.settings.DataStoreEmergencyUnlockRepository
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.EmergencyRequest
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.TestClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Runs identically against the DataStore implementation and the in-memory fake. */
abstract class BreakRepositoryContract {
    protected abstract fun create(clock: Clock): BreakRepository

    protected open fun close() = Unit

    private val clock = TestClock()
    private lateinit var repo: BreakRepository

    @Before
    fun setUp() {
        repo = create(clock)
    }

    @After
    fun tearDown() = close()

    @Test
    fun `start stores a session of the given length and end clears it`() =
        runTest {
            repo.observe().test {
                assertNull(awaitItem())
                repo.start(15)
                assertEquals(
                    BreakSession(clock.instant(), clock.instant().plus(Duration.ofMinutes(15)), 15),
                    awaitItem(),
                )
                repo.end()
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a break keeps its strictness and the choice is remembered after it ends`() =
        runTest {
            repo.lastStrictness.test {
                assertEquals(Strictness.OFF, awaitItem())
                repo.start(15, Strictness.LOCKED)
                assertEquals(Strictness.LOCKED, awaitItem())
                repo.observe().test {
                    assertEquals(Strictness.LOCKED, awaitItem()?.strictness)
                    cancelAndIgnoreRemainingEvents()
                }
                repo.end()
                expectNoEvents()
            }
        }

    @Test
    fun `start replaces the current break`() =
        runTest {
            repo.start(15)
            clock.advance(Duration.ofMinutes(1))
            repo.start(30)
            repo.observe().test {
                assertEquals(
                    BreakSession(clock.instant(), clock.instant().plus(Duration.ofMinutes(30)), 30),
                    awaitItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `an elapsed break stays until it is ended`() =
        runTest {
            repo.start(5)
            clock.advance(Duration.ofMinutes(10))
            repo.observe().test {
                assertEquals(5, awaitItem()?.lengthMins)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `sub millisecond clock precision is dropped`() =
        runTest {
            clock.set(clock.instant().plusNanos(999_999))
            repo.start(1)
            repo.observe().test {
                val session = awaitItem()
                assertEquals(session?.startedAt?.plusSeconds(60), session?.endsAt)
                assertEquals(0, session?.startedAt?.nano?.rem(1_000_000))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `end without a break is a no-op`() =
        runTest {
            repo.end()
            repo.observe().test {
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `start rejects a non positive length`() =
        runTest {
            assertFailsWith<IllegalArgumentException> { repo.start(0) }
        }
}

class FakeBreakRepositoryTest : BreakRepositoryContract() {
    override fun create(clock: Clock): BreakRepository = FakeBreakRepository(clock)
}

/** A real Preferences DataStore on a temp file. */
internal class TempDataStore(
    folder: TemporaryFolder,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "settings.preferences_pb") }

    fun close() = scope.cancel()
}

class DataStoreBreakRepositoryTest : BreakRepositoryContract() {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var ds: TempDataStore

    override fun create(clock: Clock): BreakRepository {
        ds = TempDataStore(folder)
        return DataStoreBreakRepository(ds.store, clock)
    }

    override fun close() = ds.close()
}

/** The emergency unlock survives leaving the app, so it is stored. */
class DataStoreEmergencyUnlockRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a request is stored, replaced and cleared`() =
        runTest {
            val ds = TempDataStore(folder)
            val repo = DataStoreEmergencyUnlockRepository(ds.store)
            repo.observe().test {
                assertNull(awaitItem())
                repo.start(EmergencyRequest("block:a", 10, 2))
                assertEquals(EmergencyRequest("block:a", 10, 2), awaitItem())
                repo.start(EmergencyRequest("block:b", 20, 2))
                assertEquals(EmergencyRequest("block:b", 20, 2), awaitItem())
                repo.clear()
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            ds.close()
        }
}
