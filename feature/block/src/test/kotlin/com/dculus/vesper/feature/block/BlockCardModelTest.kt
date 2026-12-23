package com.dculus.vesper.feature.block

import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.LimitPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

class BlockCardModelTest {
    private val usage = mapOf(pkg("reddit") to 20, pkg("x") to 15, pkg("instagram") to 40)

    @Test
    fun dailyLimitCountsAllAppsOfTheBlock() {
        val p = blockProgress(limitBlock(), usage)
        assertEquals(BlockProgress(35, 30), p)
        assertEquals(35f / 30f, p!!.fraction, 0.0001f)
    }

    @Test
    fun hourlyLimitHasNoMeter() {
        assertNull(blockProgress(limitBlock().copy(period = LimitPeriod.HOURLY), usage))
    }

    @Test
    fun cycleCapsUsedAtTheOpenWindow() {
        assertEquals(BlockProgress(10, 10), blockProgress(cycleBlock(), usage))
        assertEquals(BlockProgress(0, 10), blockProgress(cycleBlock(), emptyMap()))
        assertEquals(BlockProgress(6, 10), blockProgress(cycleBlock(), mapOf(pkg("youtube") to 6)))
    }

    @Test
    fun cycleScopePerAppTakesMaxAppUsage() {
        val perAppBlock =
            cycleBlock().copy(
                cycleScope = CycleScope.PER_APP,
                apps = setOf(pkg("instagram"), pkg("youtube")),
                useMins = 10,
            )
        val multiAppUsage = mapOf(pkg("instagram") to 6, pkg("youtube") to 3)
        // Max usage is instagram (6 mins), not sum (9 mins)
        assertEquals(BlockProgress(6, 10), blockProgress(perAppBlock, multiAppUsage))
    }

    @Test
    fun cycleScopeTotalSumsAllAppsUsage() {
        val totalBlock =
            cycleBlock().copy(
                cycleScope = CycleScope.TOTAL,
                apps = setOf(pkg("instagram"), pkg("youtube")),
                useMins = 10,
            )
        val multiAppUsage = mapOf(pkg("instagram") to 6, pkg("youtube") to 3)
        // Sum usage is instagram (6) + youtube (3) = 9 mins
        assertEquals(BlockProgress(9, 10), blockProgress(totalBlock, multiAppUsage))
    }

    @Test
    fun scheduleAndNowHaveNoMeter() {
        assertNull(blockProgress(scheduleBlock(), usage))
        assertNull(blockProgress(limitBlock().copy(type = BlockType.NOW), usage))
    }

    @Test
    fun nowBlockEndsAtStartPlusDuration() {
        val now =
            limitBlock().copy(
                type = BlockType.NOW,
                durationMins = 90,
                startedAt = Instant.parse("2026-03-01T21:00:30Z"),
            )
        assertEquals(LocalTime.of(22, 30), nowBlockEnds(now, ZoneOffset.UTC))
        assertEquals(LocalTime.of(3, 30), nowBlockEnds(now, ZoneOffset.ofHours(5)))
        assertNull(nowBlockEnds(now.copy(startedAt = null), ZoneOffset.UTC))
    }

    @Test
    fun titleJoinsTwoAppsThenCountsTheRest() {
        assertEquals("Instagram", blockTitle(listOf("Instagram")))
        assertEquals("Instagram + YouTube", blockTitle(listOf("Instagram", "YouTube")))
        assertEquals("Instagram + YouTube +2", blockTitle(listOf("Instagram", "YouTube", "Reddit", "X")))
    }
}
