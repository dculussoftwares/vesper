package com.dculus.vesper.core.model

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/** A daily time window. [start] is inclusive, [end] exclusive; may cross midnight. */
data class TimeRange(
    val start: LocalTime,
    val end: LocalTime,
) {
    init {
        require(start.second == 0 && start.nano == 0 && end.second == 0 && end.nano == 0) {
            "TimeRange has minute precision: $start, $end"
        }
    }

    val crossesMidnight: Boolean get() = end < start

    operator fun contains(time: LocalTime): Boolean =
        when {
            start == end -> false
            crossesMidnight -> time >= start || time < end
            else -> time >= start && time < end
        }

    /** "09:00–17:00" (en dash). Stable storage/matching form; use [format12h] for anything the user reads. */
    fun format(): String = "${start.hhmm()}$SEPARATOR${end.hhmm()}"

    /** "9:00 AM–5:00 PM" (en dash), the 12-hour form shown in the UI. */
    fun format12h(): String = "${start.format12h()}$SEPARATOR${end.format12h()}"

    companion object {
        private const val SEPARATOR = "–"
        internal val HHMM: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

        fun parse(text: String): TimeRange {
            val parts = text.split(SEPARATOR)
            require(parts.size == 2) { "Expected HH:mm${SEPARATOR}HH:mm, got: $text" }
            return try {
                TimeRange(LocalTime.parse(parts[0].trim(), HHMM), LocalTime.parse(parts[1].trim(), HHMM))
            } catch (e: DateTimeParseException) {
                throw IllegalArgumentException("Expected HH:mm${SEPARATOR}HH:mm, got: $text", e)
            }
        }
    }
}

private val CLOCK_12H: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** "9:00 AM" / "12:30 PM" / "12:00 AM". */
fun LocalTime.format12h(): String = CLOCK_12H.format(this)

private fun LocalTime.hhmm(): String = TimeRange.HHMM.format(this)
