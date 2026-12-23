package com.dculus.vesper.core.ui.text

import android.content.res.Resources
import com.dculus.vesper.core.model.DurationParts
import com.dculus.vesper.core.model.V5BigValue
import com.dculus.vesper.core.model.durationParts
import com.dculus.vesper.core.ui.R

private const val MINUTES_PER_HOUR = 60

/** Time used or left: "41m", "2h 27m", "1h 0m". */
fun Resources.usageDuration(mins: Int): String =
    if (mins < MINUTES_PER_HOUR) {
        getString(R.string.sf_duration_m, mins)
    } else {
        getString(R.string.sf_duration_h_m, mins / MINUTES_PER_HOUR, mins % MINUTES_PER_HOUR)
    }

/** A length that was set, as in a rule: "45 min", "1h", "1h 30m". */
fun Resources.ruleDuration(mins: Int): String =
    when (val parts = durationParts(mins)) {
        is DurationParts.Minutes -> getString(R.string.sf_duration_min, parts.minutes)
        is DurationParts.Hours -> getString(R.string.sf_duration_h, parts.hours)
        is DurationParts.HoursMinutes -> getString(R.string.sf_duration_h_m, parts.hours, parts.minutes)
    }

/** The shortest form, for buttons and block rows: "15m", "1h", "1h30". */
fun Resources.shortDuration(mins: Int): String =
    when (val parts = durationParts(mins)) {
        is DurationParts.Minutes -> getString(R.string.sf_duration_m, parts.minutes)
        is DurationParts.Hours -> getString(R.string.sf_duration_h, parts.hours)
        is DurationParts.HoursMinutes -> getString(R.string.sf_duration_short_h_m, parts.hours, parts.minutes)
    }

/** Units set apart, for block rows: "45 min", "1 h", "1 h 30 min". */
fun Resources.spacedDuration(mins: Int): String =
    when (val parts = durationParts(mins)) {
        is DurationParts.Minutes -> getString(R.string.sf_duration_min, parts.minutes)
        is DurationParts.Hours -> getString(R.string.sf_duration_spaced_h, parts.hours)
        is DurationParts.HoursMinutes -> getString(R.string.sf_duration_spaced_h_min, parts.hours, parts.minutes)
    }

/** The unit beside a ruler's big number. */
fun Resources.bigValueUnit(value: V5BigValue): String =
    getString(if (value.inHours) R.string.sf_unit_hours else R.string.v5_unit_min)
