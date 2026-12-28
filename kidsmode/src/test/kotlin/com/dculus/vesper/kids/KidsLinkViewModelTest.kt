package com.dculus.vesper.kids

import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.FakeLinkTokenRepository
import com.dculus.vesper.core.sync.LinkTokenRepository
import com.dculus.vesper.core.sync.LinkTokenStatus
import com.dculus.vesper.core.sync.LinkTokens
import com.dculus.vesper.kids.monitoring.SavedLinkSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

@OptIn(ExperimentalCoroutinesApi::class)
class KidsLinkViewModelTest {
    private class FakeAuth(
        private val result: String? = "child-uid",
    ) : DeviceAuth {
        override val uid: Flow<String?> = MutableStateFlow(result)

        override suspend fun ensureSignedIn(): String? = result
    }

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /**
     * The view model keeps renewing tokens forever; runTest would wait for that at the end of the test (it runs
     * the scheduler until idle), so every test stops it.
     */
    private fun KidsLinkViewModel.stop() = viewModelScope.cancel()

    private fun TestScope.clock() =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: java.time.ZoneId) = this

            override fun instant(): Instant = Instant.ofEpochMilli(testScheduler.currentTime + START)
        }

    private fun TestScope.viewModel(
        repository: FakeLinkTokenRepository,
        auth: DeviceAuth = FakeAuth(),
        store: MemoryPendingStore = MemoryPendingStore(),
    ) = KidsLinkViewModel(repository, auth, clock(), store)

    @Test
    fun showsTheQrAndCountsDown() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            val vm = viewModel(repository)
            runCurrent()
            val waiting = assertIs<KidsLinkState.Waiting>(vm.state.value)
            assertEquals(LinkTokens.uri(repository.created.single().token), waiting.uri)
            assertEquals("14:55", waiting.remaining)
            advanceTimeBy(3_001)
            assertEquals("14:52", assertIs<KidsLinkState.Waiting>(vm.state.value).remaining)
            vm.stop()
        }

    @Test
    fun expiryPublishesANewToken() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            val vm = viewModel(repository)
            runCurrent()
            val first = repository.created.single()
            advanceTimeBy(LinkTokens.TTL_MILLIS)
            runCurrent()
            assertEquals(2, repository.created.size)
            assertNotEquals(first.token, repository.created.last().token)
            assertEquals(
                LinkTokens.uri(repository.created.last().token),
                assertIs<KidsLinkState.Waiting>(vm.state.value).uri,
            )
            vm.stop()
        }

    @Test
    fun claimingTheTokenMovesToConsent() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            val vm = viewModel(repository)
            runCurrent()
            val token = repository.created.single().token
            repository.claim(token)
            runCurrent()
            assertEquals(KidsLinkState.Claimed(token), vm.state.value)
            vm.stop()
        }

    @Test
    fun aCodeAnsweredElsewhereIsReplaced() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            val vm = viewModel(repository)
            runCurrent()
            val first = repository.created.single().token
            repository.close(first)
            runCurrent()
            assertNotEquals(first, repository.created.last().token)
            assertIs<KidsLinkState.Waiting>(vm.state.value)
            vm.stop()
        }

    @Test
    fun failureOffersARetryThatWorks() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock()).apply { failCreate = true }
            val vm = viewModel(repository)
            runCurrent()
            assertEquals(KidsLinkState.Failed, vm.state.value)
            repository.failCreate = false
            vm.retry()
            runCurrent()
            assertIs<KidsLinkState.Waiting>(vm.state.value)
            vm.stop()
        }

    @Test
    fun noIdentityIsAFailureToo() =
        runTest(dispatcher) {
            val vm = viewModel(FakeLinkTokenRepository(clock()), FakeAuth(result = null))
            runCurrent()
            assertEquals(KidsLinkState.Failed, vm.state.value)
            vm.stop()
        }

    /** Delegates to a fake but shapes what `observe` emits. */
    private class ShapedRepository(
        inner: FakeLinkTokenRepository,
        private val observeBlock: (calls: Int) -> Flow<LinkTokenStatus>,
    ) : LinkTokenRepository by inner {
        private var calls = 0

        override fun observe(token: String): Flow<LinkTokenStatus> = observeBlock(calls++)
    }

    @Test
    fun aClaimThatArrivesRightAfterTheDeadlineIsStillHonoured() =
        runTest(dispatcher) {
            val backing = FakeLinkTokenRepository(clock())
            val repository =
                ShapedRepository(backing) { call ->
                    flow {
                        emit(LinkTokenStatus.OPEN)
                        // The second look (after the deadline) learns the claim a moment later.
                        if (call > 0) {
                            delay(500)
                            emit(LinkTokenStatus.CLAIMED)
                        } else {
                            awaitCancellation()
                        }
                    }
                }
            val vm = KidsLinkViewModel(repository, FakeAuth(), clock(), MemoryPendingStore())
            advanceTimeBy(LinkTokens.TTL_MILLIS + 1_000)
            runCurrent()
            assertEquals(KidsLinkState.Claimed(backing.created.single().token), vm.state.value)
            // The late claim belongs to the first token: no replacement was published.
            assertEquals(1, backing.created.size)
            vm.stop()
        }

    @Test
    fun aFailedListenerOffersARetry() =
        runTest(dispatcher) {
            val repository = ShapedRepository(FakeLinkTokenRepository(clock())) { flow { error("permission denied") } }
            val vm = KidsLinkViewModel(repository, FakeAuth(), clock(), MemoryPendingStore())
            runCurrent()
            assertEquals(KidsLinkState.Failed, vm.state.value)
            vm.stop()
        }

    @Test
    fun aRestartShowsTheSameCode() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            val store = MemoryPendingStore()
            val before = viewModel(repository, store = store)
            runCurrent()
            val token = repository.created.single().token
            before.stop()

            val after = viewModel(repository, store = store)
            runCurrent()
            assertEquals(token, assertIs<KidsLinkState.Waiting>(after.state.value).token)
            assertEquals(1, repository.created.size)
            after.stop()
        }

    @Test
    fun aClaimMadeWhileTheAppWasGoneIsNoticed() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            val store = MemoryPendingStore()
            val before = viewModel(repository, store = store)
            runCurrent()
            val token = repository.created.single().token
            before.stop()
            repository.claim(token)

            val after = viewModel(repository, store = store)
            runCurrent()
            assertEquals(KidsLinkState.Claimed(token), after.state.value)
            after.stop()
        }

    @Test
    fun anExpiredOrForeignSavedCodeIsReplaced() =
        runTest(dispatcher) {
            val repository = FakeLinkTokenRepository(clock())
            listOf(
                SavedLinkSession("K7QM2XPD", START - 1, "child-uid"),
                SavedLinkSession("K7QM2XPD", START + LinkTokens.TTL_MILLIS, "another-uid"),
            ).forEach { saved ->
                val store = MemoryPendingStore(session = saved)
                val vm = viewModel(repository, store = store)
                runCurrent()
                assertNotEquals(saved.token, assertIs<KidsLinkState.Waiting>(vm.state.value).token)
                assertEquals(repository.created.last().token, store.session?.token)
                vm.stop()
            }
        }

    private companion object {
        const val START = 1_700_000_000_000L
    }
}
