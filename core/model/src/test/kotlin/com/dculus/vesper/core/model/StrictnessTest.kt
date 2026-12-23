package com.dculus.vesper.core.model

import java.time.DayOfWeek
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StrictnessTest {
    private val now = Instant.parse("2026-10-17T10:00:00Z")

    private fun block(type: BlockType) =
        Block(
            id = "b",
            target = BlockTarget.ThisPhone,
            type = type,
            name = "n",
            apps = setOf("a", "b"),
            limitMins = 30.takeIf { type == BlockType.LIMIT },
            period = LimitPeriod.DAILY.takeIf { type == BlockType.LIMIT },
            useMins = 10.takeIf { type == BlockType.CYCLE },
            restMins = 30.takeIf { type == BlockType.CYCLE },
            range = TimeRange.parse("22:00–07:00").takeIf { type == BlockType.SCHEDULE },
            durationMins = 60.takeIf { type == BlockType.NOW },
            startedAt = now.takeIf { type == BlockType.NOW },
            days = DaysOfWeek.WEEKDAYS,
            enabled = true,
            createdAt = now,
            source = BlockSource.MANUAL,
            strictness = Strictness.WAIT,
            pauseSecs = 10.takeIf { type == BlockType.PAUSE },
        )

    private fun loosens(
        old: Block,
        change: Block.() -> Block,
    ) = isLoosening(old, old.change())

    @Test
    fun `switching off, deleting, removing apps and lowering strictness loosen`() {
        for (type in BlockType.entries) {
            val old = block(type)
            assertTrue(isLoosening(old, null))
            assertTrue(loosens(old) { copy(enabled = false) })
            assertTrue(loosens(old) { copy(apps = setOf("a")) })
            assertTrue(loosens(old) { copy(apps = setOf("a", "c")) })
            assertTrue(loosens(old) { copy(strictness = Strictness.OFF) })
            assertTrue(loosens(old) { copy(target = BlockTarget.Device("d")) })
        }
    }

    @Test
    fun `removing a category loosens, adding one or gaining an app does not`() {
        for (type in BlockType.entries) {
            val old = block(type).copy(categories = setOf(AppCategory.GAMES))
            assertTrue(loosens(old) { copy(categories = emptySet()) })
            assertTrue(loosens(old) { copy(categories = setOf(AppCategory.SOCIAL)) })
            assertFalse(loosens(old) { copy(categories = categories + AppCategory.SOCIAL) })
            // What the repository fills in is not the person's change, in either direction.
            val installed = old.copy(categoryApps = setOf("game"))
            assertFalse(isLoosening(installed, old))
            assertFalse(isLoosening(old, installed))
        }
    }

    @Test
    fun `tightening never loosens`() {
        for (type in BlockType.entries) {
            val old = block(type)
            assertFalse(isLoosening(old, old))
            assertFalse(loosens(old) { copy(apps = apps + "c") })
            assertFalse(loosens(old) { copy(strictness = Strictness.LOCKED) })
            assertFalse(loosens(old) { copy(name = "other") })
            assertFalse(loosens(old.copy(enabled = false)) { copy(enabled = true) })
        }
    }

    @Test
    fun `any change of type counts as loosening`() {
        for (from in BlockType.entries) {
            for (to in BlockType.entries - from) assertTrue(isLoosening(block(from), block(to)), "$from to $to")
        }
    }

    @Test
    fun `pauses loosen with fewer seconds or fewer days`() {
        val old = block(BlockType.PAUSE)
        assertTrue(loosens(old) { copy(pauseSecs = 5) })
        assertFalse(loosens(old) { copy(pauseSecs = 30) })
        assertTrue(loosens(old) { copy(days = DaysOfWeek.of(DayOfWeek.MONDAY)) })
        assertFalse(loosens(old) { copy(days = DaysOfWeek.ALL) })
    }

    @Test
    fun `limits`() {
        val old = block(BlockType.LIMIT)
        assertTrue(loosens(old) { copy(limitMins = 31) })
        assertFalse(loosens(old) { copy(limitMins = 29) })
        assertTrue(loosens(old) { copy(period = LimitPeriod.HOURLY) })
        assertFalse(loosens(old.copy(period = LimitPeriod.HOURLY)) { copy(period = LimitPeriod.DAILY) })
        assertTrue(loosens(old) { copy(days = DaysOfWeek.of(DayOfWeek.MONDAY)) })
        assertFalse(loosens(old) { copy(days = DaysOfWeek.ALL) })
    }

    @Test
    fun `use then lock`() {
        val old = block(BlockType.CYCLE)
        assertTrue(loosens(old) { copy(useMins = 11) })
        assertFalse(loosens(old) { copy(useMins = 9) })
        assertTrue(loosens(old) { copy(restMins = 29) })
        assertFalse(loosens(old) { copy(restMins = 31) })
        assertTrue(loosens(old.copy(cycleScope = CycleScope.TOTAL)) { copy(cycleScope = CycleScope.PER_APP) })
        assertFalse(loosens(old) { copy(cycleScope = CycleScope.TOTAL) })
        assertTrue(loosens(old) { copy(days = DaysOfWeek.NONE) })
    }

    @Test
    fun `schedules are compared minute by minute over the week`() {
        val old = block(BlockType.SCHEDULE)

        fun window(text: String) = loosens(old) { copy(range = TimeRange.parse(text)) }
        assertFalse(window("21:00–08:00"))
        assertTrue(window("22:30–07:00"))
        assertTrue(window("22:00–06:59"))
        assertTrue(window("07:00–22:00"))
        assertTrue(window("22:00–22:00"))
        assertTrue(loosens(old) { copy(days = DaysOfWeek.WEEKENDS) })
        assertFalse(loosens(old) { copy(days = DaysOfWeek.ALL) })
        // Sunday night runs into Monday, the start of the week.
        val sunday = old.copy(days = DaysOfWeek.of(DayOfWeek.SUNDAY))
        assertFalse(loosens(sunday) { copy(days = DaysOfWeek.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY)) })
    }

    @Test
    fun `block now loosens only when it would end sooner`() {
        val old = block(BlockType.NOW)
        assertTrue(loosens(old) { copy(durationMins = 30) })
        assertFalse(loosens(old) { copy(durationMins = 90) })
        // A shorter length counted from later can still end later.
        assertFalse(loosens(old) { copy(durationMins = 30, startedAt = now.plusSeconds(3_600)) })
    }

    private fun challenge(
        old: Block,
        new: Block? = null,
        inForce: Boolean = true,
        losesProgress: Boolean = false,
    ) = requiredChallenge(old, new, now, inForce, losesProgress)

    @Test
    fun `the challenge is the block's own, and locked waits when not in force`() {
        val old = block(BlockType.LIMIT)
        assertEquals(Strictness.OFF, challenge(old.copy(strictness = Strictness.OFF)))
        assertEquals(Strictness.WAIT, challenge(old))
        assertEquals(Strictness.TYPE, challenge(old.copy(strictness = Strictness.TYPE)))
        assertEquals(Strictness.LOCKED, challenge(old.copy(strictness = Strictness.LOCKED)))
        assertEquals(Strictness.WAIT, challenge(old.copy(strictness = Strictness.LOCKED), inForce = false))
    }

    @Test
    fun `no challenge for tightening, a switched off block or a finished block now`() {
        val old = block(BlockType.LIMIT)
        assertEquals(Strictness.OFF, challenge(old, old.copy(limitMins = 10)))
        assertEquals(Strictness.OFF, challenge(old.copy(enabled = false)))
        val done = block(BlockType.NOW).copy(startedAt = now.minusSeconds(3_600))
        assertEquals(Strictness.OFF, challenge(done))
        assertEquals(Strictness.WAIT, challenge(old, old.copy(limitMins = 10), losesProgress = true))
    }

    @Test
    fun `emergency unlock waits five minutes, then holds for a while`() {
        val request = EmergencyRequest("block:b", startedElapsedMs = 1_000, bootCount = 3)

        fun at(
            elapsed: Long,
            subject: String = "block:b",
            boot: Int = 3,
        ) = emergencyState(request, subject, elapsed, boot)
        assertEquals(EmergencyState.Waiting(EMERGENCY_WAIT_MS), at(1_000))
        assertEquals(EmergencyState.Waiting(1), at(EMERGENCY_WAIT_MS + 999))
        assertEquals(EmergencyState.Ready, at(EMERGENCY_WAIT_MS + 1_000))
        assertEquals(EmergencyState.None, at(EMERGENCY_WAIT_MS + EMERGENCY_WINDOW_MS + 1_000))
        assertEquals(EmergencyState.None, at(EMERGENCY_WAIT_MS + 1_000, subject = "block:other"))
        assertEquals(EmergencyState.None, at(EMERGENCY_WAIT_MS + 1_000, boot = 4))
        assertEquals(EmergencyState.None, at(500))
        assertEquals(EmergencyState.None, emergencyState(null, "block:b", 0, 3))
    }
}
