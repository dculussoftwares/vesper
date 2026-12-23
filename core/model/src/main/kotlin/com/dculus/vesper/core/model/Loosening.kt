package com.dculus.vesper.core.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.util.BitSet

/**
 * Whether replacing [old] with [new] (null = deleting it) lets any of its apps be used more than before. A change of
 * type counts, because no two types can be compared. Strictness of the person's choice is not considered here.
 */
fun isLoosening(
    old: Block,
    new: Block?,
): Boolean =
    new == null ||
        new.strictness < old.strictness ||
        (old.enabled && !new.enabled) ||
        new.target != old.target ||
        !new.apps.containsAll(old.apps) ||
        // Apps joining a category (categoryApps) are not the person's change, so only the choice is compared.
        !new.categories.containsAll(old.categories) ||
        new.type != old.type ||
        rulesLoosened(old, new)

private fun rulesLoosened(
    old: Block,
    new: Block,
): Boolean =
    when (old.type) {
        BlockType.LIMIT -> {
            limitLoosened(old, new)
        }

        BlockType.CYCLE -> {
            cycleLoosened(old, new)
        }

        BlockType.SCHEDULE -> {
            !new.weekMinutes().containsAll(old.weekMinutes())
        }

        BlockType.NOW -> {
            val end = old.nowEndsAt()
            end != null && new.nowEndsAt()?.let { it < end } != false
        }

        BlockType.PAUSE -> {
            // A shorter pause asks less of the person; so does a day without one.
            raised(new.pauseSecs, old.pauseSecs) || daysRemoved(old, new)
        }
    }

private fun limitLoosened(
    old: Block,
    new: Block,
): Boolean =
    raised(old.limitMins, new.limitMins) ||
        // The same minutes every hour are far more than once a day; the other way round is stricter.
        (old.period == LimitPeriod.DAILY && new.period != LimitPeriod.DAILY) ||
        daysRemoved(old, new)

private fun cycleLoosened(
    old: Block,
    new: Block,
): Boolean =
    raised(old.useMins, new.useMins) ||
        raised(new.restMins, old.restMins) ||
        // One shared window becoming one per app gives every app its own.
        (old.cycleScope == CycleScope.TOTAL && new.cycleScope != CycleScope.TOTAL) ||
        daysRemoved(old, new)

private fun raised(
    old: Int?,
    new: Int?,
): Boolean = old != null && (new == null || new > old)

private fun daysRemoved(
    old: Block,
    new: Block,
): Boolean = old.days.mask and new.days.mask.inv() != 0

private fun BitSet.containsAll(other: BitSet): Boolean =
    (other.clone() as BitSet)
        .apply {
            andNot(this@containsAll)
        }.isEmpty

private const val MINUTES_PER_DAY = 24 * 60

/** The minutes of the week (from Monday 00:00) a schedule covers; an overnight range runs into the next day. */
private fun Block.weekMinutes(): BitSet {
    val covered = BitSet()
    val window = range?.takeIf { it.start != it.end } ?: return covered
    val start = window.start.minuteOfDay()
    val length = (window.end.minuteOfDay() - start + MINUTES_PER_DAY) % MINUTES_PER_DAY
    DayOfWeek.entries.filter { it in days }.forEach { day ->
        val from = (day.value - 1) * MINUTES_PER_DAY + start
        repeat(length) { covered.set((from + it) % (DayOfWeek.entries.size * MINUTES_PER_DAY)) }
    }
    return covered
}

private fun LocalTime.minuteOfDay(): Int = hour * 60 + minute

/** When a "block now" block runs out; null if it never started. */
fun Block.nowEndsAt(): Instant? {
    val mins = durationMins ?: return null
    return startedAt?.plusSeconds(mins * 60L)
}

/**
 * The challenge needed before [old] becomes [new] (null = deleted). [Strictness.OFF] means none: tightening never
 * asks, and neither does a block that is switched off or a "block now" whose time is over.
 *
 * [inForce] is whether [old] is stopping something right now. [losesProgress] is true when the change would also
 * throw away the running "use, then lock" window or rest.
 */
fun requiredChallenge(
    old: Block,
    new: Block?,
    now: Instant,
    inForce: Boolean,
    losesProgress: Boolean = false,
): Strictness {
    val over = old.type == BlockType.NOW && old.nowEndsAt()?.let { it <= now } == true
    val protects = old.strictness != Strictness.OFF && old.enabled && !over
    return when {
        !protects || !(losesProgress || isLoosening(old, new)) -> Strictness.OFF
        old.strictness == Strictness.LOCKED && !inForce -> Strictness.WAIT
        else -> old.strictness
    }
}
