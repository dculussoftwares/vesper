package com.dculus.vesper.analytics

import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import com.dculus.vesper.navigation.screenName
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnalyticsUploadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun queue(max: Int = EventQueue.DEFAULT_MAX_EVENTS) = EventQueue(File(folder.root, "q/queue.jsonl"), max)

    @Test
    fun `sends everything oldest first and empties the queue`() =
        runBlocking {
            val queue = queue()
            repeat(45) { queue.add("e$it") }
            val sent = mutableListOf<String>()
            assertTrue(
                AnalyticsUploader.flush(queue) {
                    sent += it
                    SendResult.DONE
                },
            )
            assertEquals((0 until 45).map { "e$it" }, sent)
            assertEquals(0, queue.size())
        }

    @Test
    fun `a retry keeps the rest for later`() =
        runBlocking {
            val queue = queue()
            listOf("a", "b", "c").forEach { queue.add(it) }
            assertFalse(AnalyticsUploader.flush(queue) { if (it == "b") SendResult.RETRY else SendResult.DONE })
            assertEquals(listOf("b", "c"), queue.peek(10))
        }

    @Test
    fun `the queue keeps only the newest events and one per line`() =
        runBlocking {
            val queue = queue(max = 3)
            listOf("1", "2", "3", "4\n5").forEach { queue.add(it) }
            assertEquals(listOf("2", "3", "4 5"), queue.peek(10))
            queue.remove(listOf("3"))
            assertEquals(listOf("2", "4 5"), queue.peek(10))
            queue.clear()
            assertEquals(0, queue.size())
        }

    @Test
    fun `http codes decide drop or retry`() {
        assertEquals(SendResult.DONE, OpenPanelSender.resultFor(200))
        assertEquals(SendResult.DONE, OpenPanelSender.resultFor(202))
        assertEquals(SendResult.RETRY, OpenPanelSender.resultFor(302))
        assertEquals(SendResult.DONE, OpenPanelSender.resultFor(400))
        assertEquals(SendResult.DONE, OpenPanelSender.resultFor(401))
        assertEquals(SendResult.RETRY, OpenPanelSender.resultFor(408))
        assertEquals(SendResult.RETRY, OpenPanelSender.resultFor(429))
        assertEquals(SendResult.RETRY, OpenPanelSender.resultFor(503))
        assertEquals(SendResult.RETRY, OpenPanelSender.resultFor(-1))
    }

    @Test
    fun `daily summary rounds and leaves out what usage access did not give`() {
        assertEquals(
            mapOf(
                Props.SCREEN_TIME_MINUTES to 185L,
                Props.UNLOCKS to 40L,
                Props.BLOCKS_FIRED to "6-10",
                Props.ACTIVE_BLOCKS to "2",
                Props.GOAL_MET to false,
            ),
            dailySummary(183, 41, 7, 2, 180),
        )
        val noAccess = dailySummary(null, null, 0, 1, 180)
        assertEquals(null, noAccess[Props.SCREEN_TIME_MINUTES])
        assertEquals(null, noAccess[Props.GOAL_MET])
    }

    @Test
    fun `screen names drop the package and the arguments`() {
        assertEquals("Home", screenName("com.dculus.vesper.core.navigation.Home"))
        assertEquals("RemoteDevice", screenName("com.dculus.vesper.core.navigation.RemoteDevice/{deviceId}"))
        assertEquals("BlockWizard", screenName("com.dculus.vesper.core.navigation.BlockWizard?target={target}"))
        assertEquals(null, screenName(null))
        assertEquals(null, screenName(""))
    }
}
