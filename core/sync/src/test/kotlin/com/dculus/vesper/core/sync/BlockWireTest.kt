package com.dculus.vesper.core.sync

import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.TimeRange
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockWireTest {
    private val at = Instant.parse("2026-10-17T10:00:00Z")

    private fun base(
        type: BlockType,
        target: BlockTarget = BlockTarget.Device("d1"),
    ) = Block(
        id = "b1",
        target = target,
        type = type,
        name = "Name",
        apps = setOf("com.b", "com.a"),
        limitMins = null,
        period = null,
        useMins = null,
        restMins = null,
        range = null,
        durationMins = null,
        startedAt = null,
        days = DaysOfWeek.WEEKDAYS,
        enabled = true,
        createdAt = at,
        source = BlockSource.AI,
    )

    private fun roundTrip(block: Block) = parseWireBlock(block.id, block.toWire())

    @Test
    fun everyBlockTypeSurvivesTheTripAsAThisPhoneBlock() {
        val blocks =
            listOf(
                base(BlockType.LIMIT).copy(limitMins = 30, period = LimitPeriod.HOURLY),
                base(BlockType.CYCLE).copy(useMins = 10, restMins = 30),
                base(BlockType.CYCLE).copy(useMins = 10, restMins = 30, cycleScope = CycleScope.TOTAL),
                base(BlockType.SCHEDULE).copy(range = TimeRange.parse("22:00–07:00")),
                base(BlockType.NOW).copy(durationMins = 60, startedAt = at),
            )
        for (block in blocks) {
            assertEquals(block.copy(target = BlockTarget.ThisPhone), roundTrip(block))
        }
    }

    /** Categories are this phone's own: nothing about them goes to a child's phone. */
    @Test
    fun categoriesAreNeverSent() {
        val block = base(BlockType.LIMIT).copy(limitMins = 30, period = LimitPeriod.DAILY)
        val withCategory = block.copy(categories = setOf(AppCategory.GAMES), categoryApps = setOf("com.game"))
        assertEquals(block.toWire(), withCategory.toWire())
    }

    /** Strict mode is this phone's own: a child's phone, old or new, never hears of it. */
    @Test
    fun strictnessIsNeverSentAndNotNeeded() {
        val block = base(BlockType.LIMIT).copy(limitMins = 30, period = LimitPeriod.DAILY)
        for (strictness in Strictness.entries) {
            assertEquals(block.toWire(), block.copy(strictness = strictness).toWire())
        }
        assertEquals(Strictness.OFF, roundTrip(block.copy(strictness = Strictness.LOCKED))?.strictness)
    }

    @Test
    fun wireKeysAreOnlyOnesTheRulesAllow() {
        val allowed =
            setOf(
                "id",
                "type",
                "name",
                "apps",
                "limitMins",
                "period",
                "useMins",
                "restMins",
                "range",
                "durationMins",
                "startedAt",
                "days",
                "enabled",
                "createdAt",
                "source",
                "cycleScope",
            )
        val wire = base(BlockType.SCHEDULE).copy(range = TimeRange.parse("09:00–17:00")).toWire()
        assertEquals(emptySet(), wire.keys - allowed)
        assertEquals(mapOf("start" to "09:00", "end" to "17:00"), wire["range"])
        assertEquals(listOf("com.a", "com.b"), wire["apps"])
        assertEquals(31, wire["days"])
    }

    @Test
    fun aPauseStaysOnThisPhone() {
        val pause = base(BlockType.PAUSE).copy(pauseSecs = 10)
        // No new key on the wire, and a child phone would not enforce the document if it got one.
        assertEquals(base(BlockType.PAUSE).toWire(), pause.toWire())
        assertNull(roundTrip(pause))
    }

    @Test
    fun aDocumentMissingItsTypeFieldsIsIgnored() {
        assertNull(parseWireBlock("x", base(BlockType.LIMIT).toWire()))
        assertNull(parseWireBlock("x", base(BlockType.NOW).copy(durationMins = 5).toWire()))
    }

    @Test
    fun garbageIsIgnoredInsteadOfThrowing() {
        assertNull(parseWireBlock("x", emptyMap()))
        assertNull(parseWireBlock("x", mapOf("type" to "LIMIT", "days" to 500L, "enabled" to true)))
        val badRange = base(BlockType.SCHEDULE).toWire() + ("range" to mapOf("start" to "9", "end" to "10"))
        assertNull(parseWireBlock("x", badRange))
    }
}
