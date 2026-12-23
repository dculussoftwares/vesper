package com.dculus.vesper.core.model

import java.time.DayOfWeek

/** How a set of days reads. The UI words each case; [Listed] is named day by day, Monday first. */
sealed interface DaysText {
    data object EveryDay : DaysText

    /** Monday to Friday. */
    data object Weekdays : DaysText

    /** Saturday and Sunday. */
    data object Weekends : DaysText

    data object NoDays : DaysText

    data class Listed(
        val days: List<DayOfWeek>,
    ) : DaysText
}

fun daysText(days: DaysOfWeek): DaysText =
    when {
        days == DaysOfWeek.ALL -> DaysText.EveryDay
        days == DaysOfWeek.WEEKDAYS -> DaysText.Weekdays
        days == DaysOfWeek.WEEKENDS -> DaysText.Weekends
        days.isEmpty -> DaysText.NoDays
        else -> DaysText.Listed(DayOfWeek.entries.filter { it in days })
    }

private const val MAX_LISTED_APPS = 2

/** The apps of a sentence: the first two by name and how many [more] there are. [shown] is empty without apps. */
data class SummaryApps(
    val shown: List<String>,
    val more: Int = 0,
)

/** The summary card of wizard step 3 (v5, V5_SPEC §5), as data: the UI words it in the viewer's language. */
sealed interface BlockSentence {
    val apps: SummaryApps

    data class Limit(
        override val apps: SummaryApps,
        val mins: Int,
        val period: LimitPeriod,
        val days: DaysText,
    ) : BlockSentence

    data class Cycle(
        override val apps: SummaryApps,
        val useMins: Int,
        val restMins: Int,
        val days: DaysText,
    ) : BlockSentence

    data class Schedule(
        override val apps: SummaryApps,
        val range: TimeRange,
        val days: DaysText,
    ) : BlockSentence

    data class Now(
        override val apps: SummaryApps,
        val mins: Int,
    ) : BlockSentence

    data class Pause(
        override val apps: SummaryApps,
        val secs: Int,
        val days: DaysText,
    ) : BlockSentence
}

/** [appLabels] are the display names of the selected apps, in selection order. */
object BlockSummary {
    fun apps(appLabels: List<String>): SummaryApps =
        SummaryApps(appLabels.take(MAX_LISTED_APPS), (appLabels.size - MAX_LISTED_APPS).coerceAtLeast(0))

    fun sentence(
        draft: BlockDraft,
        appLabels: List<String>,
    ): BlockSentence {
        val apps = apps(appLabels)
        val days = daysText(draft.days)
        return when (draft.type) {
            BlockType.LIMIT -> BlockSentence.Limit(apps, draft.mins, draft.period, days)
            BlockType.CYCLE -> BlockSentence.Cycle(apps, draft.use, draft.rest, days)
            BlockType.SCHEDULE -> BlockSentence.Schedule(apps, draft.range, days)
            BlockType.NOW -> BlockSentence.Now(apps, draft.now)
            BlockType.PAUSE -> BlockSentence.Pause(apps, draft.pauseSecs, days)
        }
    }
}

/**
 * The name a new block gets. It is stored in [Block.name] and sent to a child's phone, where older apps show it as it
 * is, so it stays in English; the UI shows the viewer's own words for it instead. Never change these values.
 */
fun generatedBlockName(type: BlockType): String =
    when (type) {
        BlockType.LIMIT -> "Time limit"
        BlockType.CYCLE -> "Use, then rest"
        BlockType.SCHEDULE -> "Scheduled block"
        BlockType.NOW -> "Quick block"
        BlockType.PAUSE -> "Pause before opening"
    }
