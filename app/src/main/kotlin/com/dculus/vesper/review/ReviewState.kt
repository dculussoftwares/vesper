package com.dculus.vesper.review

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Everything that decides whether to ask for a Play rating. */
internal data class ReviewState(
    val fromPlay: Boolean,
    val firstInstalledAt: Instant,
    /** Days of the last [BLOCK_WINDOW_DAYS] on which something was blocked, see [blockDays]. */
    val blockDays: Int,
    val lastRequestAt: Instant?,
    val requestCount: Int,
)

internal const val MIN_BLOCK_DAYS = 3
internal const val BLOCK_WINDOW_DAYS = 7L
internal const val MAX_REQUESTS = 3
internal val MIN_INSTALL_AGE: Duration = Duration.ofDays(7)
internal val MIN_REQUEST_GAP: Duration = Duration.ofDays(90)

/**
 * A good moment to ask: installed from Play a week ago or more, blocking really worked lately, and neither asked in
 * the last 90 days nor [MAX_REQUESTS] times already. A clock set back makes the durations short, so it never asks.
 */
internal fun shouldAskForReview(
    state: ReviewState,
    now: Instant,
): Boolean =
    state.fromPlay &&
        state.requestCount < MAX_REQUESTS &&
        Duration.between(state.firstInstalledAt, now) >= MIN_INSTALL_AGE &&
        state.blockDays >= MIN_BLOCK_DAYS &&
        (state.lastRequestAt == null || Duration.between(state.lastRequestAt, now) >= MIN_REQUEST_GAP)

/** The start of the oldest of the last [BLOCK_WINDOW_DAYS] local days, today included. */
internal fun blockWindowStart(clock: Clock): Instant =
    clock
        .instant()
        .atZone(clock.zone)
        .toLocalDate()
        .minusDays(BLOCK_WINDOW_DAYS - 1)
        .atStartOfDay(clock.zone)
        .toInstant()

/** How many different local days [times] fall on. */
internal fun blockDays(
    times: List<Instant>,
    zone: ZoneId,
): Int = times.mapTo(HashSet()) { it.atZone(zone).toLocalDate() }.size
