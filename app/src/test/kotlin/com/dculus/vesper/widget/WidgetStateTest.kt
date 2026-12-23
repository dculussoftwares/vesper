package com.dculus.vesper.widget

import com.dculus.vesper.core.blocking.evaluator.AppUsageSnapshot
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A Wednesday. */
private val NOW: ZonedDateTime = ZonedDateTime.of(2026, 12, 23, 15, 10, 0, 0, ZoneOffset.UTC)

private fun limit(
    id: String,
    vararg apps: String,
    mins: Int = 60,
    period: LimitPeriod = LimitPeriod.DAILY,
    enabled: Boolean = true,
    days: DaysOfWeek = DaysOfWeek.ALL,
    type: BlockType = BlockType.LIMIT,
) = Block(
    id = id,
    target = BlockTarget.ThisPhone,
    type = type,
    name = "Time limit",
    apps = apps.toSet(),
    limitMins = mins,
    period = period,
    useMins = null,
    restMins = null,
    range = null,
    durationMins = null,
    startedAt = null,
    days = days,
    enabled = enabled,
    createdAt = Instant.EPOCH,
    source = BlockSource.MANUAL,
)

private fun used(
    todayMins: Long,
    hourMins: Long = 0,
) = AppUsageSnapshot(todayMins * 60_000, hourMins * 60_000)

private fun inputs(
    blocks: List<Block> = emptyList(),
    usage: Map<String, AppUsageSnapshot> = emptyMap(),
    screenTime: ScreenTimeUi? = ScreenTimeUi(85, 180),
    breakSession: BreakSession? = null,
) = WidgetInputs(NOW, screenTime, blocks, usage, mapOf("yt" to "YouTube", "ig" to "Instagram"), breakSession)

private fun breakEndingIn(mins: Long) =
    BreakSession(NOW.toInstant().minusSeconds(600), NOW.toInstant().plusSeconds(mins * 60), 30)

class WidgetStateTest {
    @Test
    fun `lists the three limits closest to running out first`() {
        val state =
            widgetState(
                inputs(
                    blocks =
                        listOf(
                            limit("plenty", "a"),
                            limit("spent", "b"),
                            limit("some", "yt"),
                            limit("little", "ig"),
                        ),
                    usage = mapOf("b" to used(90), "yt" to used(30), "ig" to used(50)),
                ),
            )

        assertEquals(listOf("spent", "little", "some"), state.limits.map { it.blockId })
        assertEquals(listOf(0, 10, 30), state.limits.map { it.leftMins })
        assertEquals("Instagram", state.limits[1].appLabel)
    }

    @Test
    fun `a block of several apps counts them together`() {
        val row =
            widgetState(inputs(listOf(limit("a", "yt", "ig")), mapOf("yt" to used(20), "ig" to used(15))))
                .limits
                .single()

        assertEquals("Instagram", row.appLabel)
        assertEquals(1, row.moreApps)
        assertEquals(25, row.leftMins)
    }

    @Test
    fun `an hourly limit counts this hour only and a started minute counts as left`() {
        val usage = mapOf("yt" to AppUsageSnapshot(todayMs = 3_600_000, thisHourMs = 599_000))

        val row = widgetState(inputs(listOf(limit("h", "yt", mins = 10, period = LimitPeriod.HOURLY)), usage))

        assertEquals(1, row.limits.single().leftMins)
    }

    @Test
    fun `leaves out blocks that do not count today`() {
        val state =
            widgetState(
                inputs(
                    listOf(
                        limit("off", "a", enabled = false),
                        limit("weekend", "b", days = DaysOfWeek.WEEKENDS),
                        limit("schedule", "c", type = BlockType.SCHEDULE),
                    ),
                ),
            )

        assertEquals(emptyList(), state.limits)
    }

    @Test
    fun `shows when a running break ends`() {
        val session = breakEndingIn(20)

        assertEquals(session.endsAt, widgetState(inputs(breakSession = session)).breakEndsAt)
    }

    @Test
    fun `a break that ran out is no break`() {
        assertNull(widgetState(inputs(breakSession = breakEndingIn(0))).breakEndsAt)
    }

    @Test
    fun `without usage access shows no numbers`() {
        val state = widgetState(inputs(listOf(limit("a", "yt")), screenTime = null, breakSession = breakEndingIn(5)))

        assertNull(state.screenTime)
        assertEquals(emptyList(), state.limits)
        assertEquals(breakEndingIn(5).endsAt, state.breakEndsAt)
    }
}
