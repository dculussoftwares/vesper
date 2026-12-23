package com.dculus.vesper.feature.block

import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockAnalyticsTest {
    @Test
    fun `targets are self or child, never the phone`() {
        assertEquals("self", BlockTarget.ThisPhone.analyticsName())
        assertEquals("child", BlockTarget.Device("device-42").analyticsName())
    }

    @Test
    fun `each block type sends its own length, rounded`() {
        assertEquals(30L, blockProperties(limitBlock())[Props.MINUTES])
        assertEquals(10L, blockProperties(cycleBlock())[Props.MINUTES])
        assertEquals(null, blockProperties(scheduleBlock())[Props.MINUTES])
        val now = cycleBlock().copy(type = BlockType.NOW, useMins = null, durationMins = 43)
        assertEquals(45L, blockProperties(now)[Props.MINUTES])
        // The limit wins over the other lengths, then use, then duration.
        assertEquals(20L, blockProperties(cycleBlock().copy(limitMins = 22, durationMins = 90))[Props.MINUTES])
        assertEquals(10L, blockProperties(cycleBlock().copy(durationMins = 90))[Props.MINUTES])
    }

    @Test
    fun `categories are sent by name and their apps are not`() {
        val block =
            limitBlock().copy(categories = setOf(AppCategory.VIDEO, AppCategory.SOCIAL), categoryApps = setOf("p"))
        val props = blockProperties(block)
        assertEquals("social,video", props[Props.CATEGORIES])
        assertEquals(2, props[Props.APP_COUNT])
        assertEquals(block.apps.sorted().joinToString(","), props[Props.APPS])
        assertEquals(null, blockProperties(limitBlock())[Props.CATEGORIES])
    }

    @Test
    fun `apps are sorted and capped at ten, the count is the full count`() {
        val apps = (1..12).map { "com.example.app%02d".format(13 - it) }.toSet()
        val props = blockProperties(limitBlock(target = BlockTarget.Device("d")).copy(apps = apps))
        assertEquals(12, props[Props.APP_COUNT])
        assertEquals(apps.sorted().take(10).joinToString(","), props[Props.APPS])
        assertEquals(BlockType.LIMIT, props[Props.TYPE])
        assertEquals("child", props[Props.TARGET])
    }
}
