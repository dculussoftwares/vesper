package com.dculus.vesper.core.ui.text

import android.content.Context
import android.text.format.DateFormat
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.ui.R
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val NARROW_NO_BREAK_SPACE = '\u202F'

/** "9:00 AM" or "09:00": the viewer's language and 12/24-hour setting. */
fun Context.formatTime(time: LocalTime): String {
    val locale = resources.configuration.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(this)) "Hm" else "hm"
    // Newer locale data puts a narrow space before AM/PM; a plain one is what the app has always shown.
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton).replace(NARROW_NO_BREAK_SPACE, ' ')
    return DateTimeFormatter.ofPattern(pattern, locale).format(time)
}

/** "9:00 AM–5:00 PM". */
fun Context.formatTimeRange(range: TimeRange): String =
    getString(R.string.sf_time_range, formatTime(range.start), formatTime(range.end))

/** A stored "HH:mm" bound, as [formatTime]; text that is not a valid time is shown as it is. */
fun Context.formatStoredTime(stored: String): String =
    runCatching { formatTime(LocalTime.parse(stored)) }.getOrDefault(stored)
