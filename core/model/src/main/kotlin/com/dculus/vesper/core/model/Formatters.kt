package com.dculus.vesper.core.model

import kotlin.math.ceil
import kotlin.math.floor

private const val MINUTES_PER_HOUR = 60

/** A length of time split for display. The words and the units are chosen by the UI, in the viewer's language. */
sealed interface DurationParts {
    /** Under an hour. */
    data class Minutes(
        val minutes: Int,
    ) : DurationParts

    /** A whole number of hours. */
    data class Hours(
        val hours: Int,
    ) : DurationParts

    data class HoursMinutes(
        val hours: Int,
        val minutes: Int,
    ) : DurationParts
}

fun durationParts(minutes: Int): DurationParts =
    when {
        minutes < MINUTES_PER_HOUR -> DurationParts.Minutes(minutes)
        minutes % MINUTES_PER_HOUR == 0 -> DurationParts.Hours(minutes / MINUTES_PER_HOUR)
        else -> DurationParts.HoursMinutes(minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)
    }

private fun two(v: Long) = v.toString().padStart(2, '0')

/** Countdown "m:ss", rounding up to the next second; negative clamps to 0. Digits only, the same in every language. */
fun mmss(millis: Long): String {
    val s = maxOf(0L, ceil(millis / 1000.0).toLong())
    return "${s / 60}:${two(s % 60)}"
}

/** "hh:mm:ss", rounding down; negative clamps to 0. Digits only, the same in every language. */
fun hms(millis: Long): String {
    val s = maxOf(0L, floor(millis / 1000.0).toLong())
    return "${two(s / 3600)}:${two((s / 60) % 60)}:${two(s % 60)}"
}

/**
 * The big number beside a v5 ruler (prototype `bigOf`): 45 is "45" in minutes, 90 is "1:30" in hours. The UI names
 * the unit.
 */
data class V5BigValue(
    val value: String,
    val inHours: Boolean,
)

fun v5BigValue(minutes: Int): V5BigValue =
    when (val parts = durationParts(minutes)) {
        is DurationParts.Minutes -> V5BigValue(parts.minutes.toString(), inHours = false)
        is DurationParts.Hours -> V5BigValue(parts.hours.toString(), inHours = true)
        is DurationParts.HoursMinutes -> V5BigValue("${parts.hours}:${two(parts.minutes.toLong())}", inHours = true)
    }
