package com.dculus.vesper.kids.monitoring

import com.dculus.vesper.core.sync.DeviceLinkState
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.FakeKidsHomeRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class LinkWatcherTest {
    private val target = DeviceTarget("parent-1", "device-1")
    private val home = FakeKidsHomeRepository()
    private val watcher = LinkWatcher(home)

    @Test
    fun staysQuietWhileLinkedAndReturnsWhenTheServerSaysGone() =
        runTest(timeout = 10.minutes) {
            var gone = false
            val job =
                launch {
                    watcher.untilGone(target)
                    gone = true
                }
            home.link.emit(DeviceLinkState.Linked)
            runCurrent()
            assertEquals(false, gone)

            home.link.emit(DeviceLinkState.Gone)
            runCurrent()
            assertEquals(true, gone)
            job.join()
        }

    @Test
    fun aSingleRefusedReadIsNotEnough() =
        runTest(timeout = 10.minutes) {
            // Refused once (say, a rejected App Check token), then the device is readable again.
            home.queueRun(DeviceLinkState.Unreadable)
            var gone = false
            val job =
                launch {
                    watcher.untilGone(target)
                    gone = true
                }
            home.link.emit(DeviceLinkState.Linked)
            advanceTimeBy(LinkWatcher.RECHECK_MILLIS + 1)
            runCurrent()
            assertEquals(false, gone)
            assertEquals(2, home.linkWatches)
            job.cancel()
        }

    @Test
    fun readsThatKeepBeingRefusedCountAsGone() =
        runTest(timeout = 10.minutes) {
            repeat(LinkWatcher.REFUSALS_TO_CONFIRM) { home.queueRun(DeviceLinkState.Unreadable) }
            watcher.untilGone(target)
            assertEquals(LinkWatcher.REFUSALS_TO_CONFIRM, home.linkWatches)
        }

    @Test
    fun aLinkedReadInBetweenStartsTheCountOver() =
        runTest(timeout = 10.minutes) {
            val n = LinkWatcher.REFUSALS_TO_CONFIRM
            repeat(n - 1) { home.queueRun(DeviceLinkState.Unreadable) }
            // Linked and then refused again: the earlier refusals no longer count.
            home.queueRun(DeviceLinkState.Linked, DeviceLinkState.Unreadable)
            repeat(n - 1) { home.queueRun(DeviceLinkState.Unreadable) }
            watcher.untilGone(target)
            assertEquals((n - 1) + 1 + (n - 1), home.linkWatches)
        }

    @Test
    fun aFailedLookBetweenRefusalsBreaksTheRun() =
        runTest(timeout = 10.minutes) {
            val n = LinkWatcher.REFUSALS_TO_CONFIRM
            repeat(n - 1) { home.queueRun(DeviceLinkState.Unreadable) }
            home.linkFlows.addLast(flow { throw IOException("offline") })
            repeat(n) { home.queueRun(DeviceLinkState.Unreadable) }
            watcher.untilGone(target)
            // Refusals, a failure (count restarts), then n more in a row.
            assertEquals((n - 1) + 1 + n, home.linkWatches)
        }
}
