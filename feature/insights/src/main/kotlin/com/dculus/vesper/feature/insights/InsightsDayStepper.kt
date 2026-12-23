package com.dculus.vesper.feature.insights

import com.dculus.vesper.core.usage.UsageRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** How far back the day stepper goes: today (0) and the stored history. */
internal const val OLDEST_DAY_OFFSET = -UsageRepository.HISTORY_DAYS

/** How far back the week stepper goes: every week that still has its seven days stored. */
internal const val OLDEST_WEEK_OFFSET = -((UsageRepository.HISTORY_DAYS + 1) / WEEK_DAYS - 1)

/** Title of the day stepper; the weekday name is locale-formatted, the other two are string resources. */
internal sealed interface DayTitle {
    data object Today : DayTitle

    data object Yesterday : DayTitle

    data class Weekday(
        val name: String,
    ) : DayTitle
}

internal fun dayTitle(
    offset: Int,
    date: LocalDate,
    locale: Locale = Locale.getDefault(),
): DayTitle =
    when (offset) {
        0 -> DayTitle.Today
        -1 -> DayTitle.Yesterday
        else -> DayTitle.Weekday(date.dayOfWeek.getDisplayName(TextStyle.FULL, locale))
    }

/** "06 OCT". */
internal fun dayDateLabel(
    date: LocalDate,
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter.ofPattern("dd MMM", locale).format(date).uppercase(locale)

internal fun canStepBack(offset: Int): Boolean = offset > OLDEST_DAY_OFFSET

internal fun canStepForward(offset: Int): Boolean = offset < 0

internal fun canStepBackWeek(offset: Int): Boolean = offset > OLDEST_WEEK_OFFSET

/** "16 Dec". */
internal fun shortDate(
    date: LocalDate,
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter.ofPattern("d MMM", locale).format(date)
