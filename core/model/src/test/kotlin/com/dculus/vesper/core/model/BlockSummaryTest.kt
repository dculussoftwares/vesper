package com.dculus.vesper.core.model

import java.time.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

class BlockSummaryTest {
    private val ig = listOf("Instagram")
    private val two = listOf("Instagram", "YouTube")
    private val three = listOf("Instagram", "YouTube", "Reddit")
    private val four = listOf("Instagram", "YouTube", "Reddit", "X")

    private fun draft(
        type: BlockType,
        change: BlockDraft.() -> BlockDraft = { this },
    ) = BlockDraft(type = type).change()

    @Test
    fun appsAreCutToTwoAndACount() {
        assertEquals(SummaryApps(emptyList()), BlockSummary.apps(emptyList()))
        assertEquals(SummaryApps(ig), BlockSummary.apps(ig))
        assertEquals(SummaryApps(two), BlockSummary.apps(two))
        assertEquals(SummaryApps(two, more = 1), BlockSummary.apps(three))
        assertEquals(SummaryApps(two, more = 2), BlockSummary.apps(four))
    }

    @Test
    fun days() {
        assertEquals(DaysText.EveryDay, daysText(DaysOfWeek.ALL))
        assertEquals(DaysText.Weekdays, daysText(DaysOfWeek.WEEKDAYS))
        assertEquals(DaysText.Weekends, daysText(DaysOfWeek.WEEKENDS))
        assertEquals(DaysText.NoDays, daysText(DaysOfWeek.NONE))
        assertEquals(
            DaysText.Listed(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)),
            daysText(DaysOfWeek.of(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY)),
        )
    }

    @Test
    fun sentencesCarryTheDraft() {
        val range = TimeRange.parse("22:00–07:00")
        assertEquals(
            BlockSentence.Limit(SummaryApps(two), 45, LimitPeriod.HOURLY, DaysText.EveryDay),
            BlockSummary.sentence(
                draft(BlockType.LIMIT) { copy(mins = 45, period = LimitPeriod.HOURLY, days = DaysOfWeek.ALL) },
                two,
            ),
        )
        assertEquals(
            BlockSentence.Cycle(SummaryApps(two, more = 1), 10, 30, DaysText.Weekends),
            BlockSummary.sentence(draft(BlockType.CYCLE) { copy(days = DaysOfWeek.WEEKENDS) }, three),
        )
        assertEquals(
            BlockSentence.Schedule(SummaryApps(ig), range, DaysText.Weekdays),
            BlockSummary.sentence(draft(BlockType.SCHEDULE) { copy(range = range) }, ig),
        )
        assertEquals(
            BlockSentence.Now(SummaryApps(emptyList()), 60),
            BlockSummary.sentence(draft(BlockType.NOW), emptyList()),
        )
        assertEquals(
            BlockSentence.Pause(SummaryApps(ig), DEFAULT_PAUSE_SECONDS, DaysText.Weekdays),
            BlockSummary.sentence(draft(BlockType.PAUSE), ig),
        )
    }

    /** These values are stored and sent to a child's phone; older apps show them as they are. */
    @Test
    fun storedNamesNeverChange() {
        assertEquals(
            listOf("Time limit", "Use, then rest", "Scheduled block", "Quick block", "Pause before opening"),
            BlockType.entries.map(::generatedBlockName),
        )
    }
}
