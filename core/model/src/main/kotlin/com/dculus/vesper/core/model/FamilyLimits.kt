package com.dculus.vesper.core.model

import java.time.Instant
import java.time.LocalDate

/** The shortest and longest daily screen-time limit a parent can set, in minutes. */
const val MIN_DAILY_LIMIT_MINS = 30
const val MAX_DAILY_LIMIT_MINS = 720

/** The most extra minutes one "give more time" can carry (the Firestore rules enforce the same bound). */
const val MAX_BONUS_MINS = 120

/** The choices the parent is offered for extra time. */
val BONUS_MINUTES_OPTIONS: List<Int> = listOf(15, 30, 60)

/**
 * What a child's phone reports as `familyVersion` on its device doc once it enforces daily limits, bedtime and bonus
 * time. A phone without it runs an older Vesper Kids that ignores them.
 */
const val FAMILY_VERSION = 1

/** A nightly window in which every app but the always-open ones is locked; [days] are the days it starts on. */
data class Bedtime(
    val range: TimeRange,
    val days: DaysOfWeek,
)

/** The limits a parent set for a child's whole phone; null means off. */
data class FamilyLimits(
    /** Total screen time allowed per day, [MIN_DAILY_LIMIT_MINS]..[MAX_DAILY_LIMIT_MINS]. */
    val dailyMins: Int? = null,
    val bedtime: Bedtime? = null,
) {
    val isEmpty: Boolean get() = dailyMins == null && bedtime == null
}

/** Extra minutes on the daily limit, counting on [date] (the child's local day) only. */
data class DayBonus(
    val date: LocalDate,
    val mins: Int,
)

/** Extra minutes on one app; the app is open until [until]. */
data class AppBonus(
    val pkg: String,
    val mins: Int,
    val until: Instant,
)

/** Everything a child's phone holds of the family limits. Empty on a phone that is not a linked child. */
data class FamilyRules(
    val limits: FamilyLimits = FamilyLimits(),
    val bonuses: List<DayBonus> = emptyList(),
    /** For display only: the app itself is opened by a temporary allowance. */
    val appBonuses: List<AppBonus> = emptyList(),
) {
    fun bonusMins(date: LocalDate): Int = bonuses.filter { it.date == date }.sumOf { it.mins }
}
