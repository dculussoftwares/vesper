package com.dculus.vesper.core.ui.text

import android.content.res.Resources
import com.dculus.vesper.core.model.DaysText
import com.dculus.vesper.core.ui.R
import java.time.DayOfWeek
import java.time.format.TextStyle

/** "Instagram, YouTube, Reddit", with the viewer's own separator. */
fun Resources.commaList(items: List<String>): String =
    if (items.isEmpty()) "" else items.reduce { list, next -> getString(R.string.sf_list_two, list, next) }

/** "Mon, Wed". */
fun Resources.weekdayList(days: List<DayOfWeek>): String =
    commaList(days.map { it.getDisplayName(TextStyle.SHORT, configuration.locales[0]) })

/** Days on their own, as in a block row: "Every day", "Mon–Fri", "Sat–Sun", "No days" or the day names. */
fun Resources.daysTitle(days: DaysText): String =
    when (days) {
        DaysText.EveryDay -> getString(R.string.sf_block_days_every_day)
        DaysText.Weekdays -> getString(R.string.sf_block_days_weekdays)
        DaysText.Weekends -> getString(R.string.sf_block_days_weekends)
        DaysText.NoDays -> getString(R.string.sf_block_days_none)
        is DaysText.Listed -> weekdayList(days.days)
    }

/** Days inside a sentence: "every day", "Mon–Fri", "weekends", "no days" or the day names. */
fun Resources.daysInSentence(days: DaysText): String =
    when (days) {
        DaysText.EveryDay -> getString(R.string.sf_days_inline_every_day)
        DaysText.Weekdays -> getString(R.string.sf_days_inline_weekdays)
        DaysText.Weekends -> getString(R.string.sf_days_inline_weekends)
        DaysText.NoDays -> getString(R.string.sf_days_inline_none)
        is DaysText.Listed -> weekdayList(days.days)
    }
