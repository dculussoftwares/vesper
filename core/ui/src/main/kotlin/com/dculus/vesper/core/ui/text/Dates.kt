package com.dculus.vesper.core.ui.text

import android.text.format.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * [date] in [pattern], a java.time pattern that comes from a string resource so a language can reorder it. A pattern
 * that cannot be read (a slip in a translation, or the pseudolocale's accented letters) gives way to the locale's own
 * layout of the [skeleton] fields, so a date can never crash a screen.
 */
fun formatDate(
    date: LocalDate,
    pattern: String,
    skeleton: String,
    locale: Locale,
): String {
    val formatter =
        runCatching { DateTimeFormatter.ofPattern(pattern, locale) }
            .getOrElse { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale) }
    return formatter.format(date)
}
