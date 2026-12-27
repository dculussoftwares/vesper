package com.dculus.vesper.review

import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReviewEligibilityTest {
    private val now = Instant.parse("2026-06-20T12:00:00Z")
    private val second = Duration.ofSeconds(1)
    private val eligible =
        ReviewState(
            fromPlay = true,
            firstInstalledAt = now - Duration.ofDays(30),
            blockDays = 3,
            lastRequestAt = null,
            requestCount = 0,
        )

    private fun asks(state: ReviewState) = shouldAskForReview(state, now)

    private fun daysAgo(days: Long) = now - Duration.ofDays(days)

    @Test
    fun asksWhenEverythingHolds() = assertTrue(asks(eligible))

    @Test
    fun waitsSevenDaysAfterInstall() {
        assertFalse(asks(eligible.copy(firstInstalledAt = daysAgo(6))))
        assertFalse(asks(eligible.copy(firstInstalledAt = daysAgo(7) + second)))
        assertTrue(asks(eligible.copy(firstInstalledAt = daysAgo(7))))
    }

    @Test
    fun needsBlockingOnThreeDays() {
        assertFalse(asks(eligible.copy(blockDays = 2)))
        assertTrue(asks(eligible.copy(blockDays = 3)))
    }

    @Test
    fun leavesNinetyDaysBetweenRequests() {
        val asked = eligible.copy(requestCount = 1)
        assertFalse(asks(asked.copy(lastRequestAt = daysAgo(89))))
        assertFalse(asks(asked.copy(lastRequestAt = daysAgo(90) + second)))
        assertTrue(asks(asked.copy(lastRequestAt = daysAgo(90))))
    }

    @Test
    fun asksAtMostThreeTimes() {
        val old = eligible.copy(lastRequestAt = daysAgo(365))
        assertTrue(asks(old.copy(requestCount = 2)))
        assertFalse(asks(old.copy(requestCount = 3)))
    }

    @Test
    fun neverAsksWithAClockSetBack() {
        assertFalse(asks(eligible.copy(firstInstalledAt = now + Duration.ofDays(1))))
        assertFalse(asks(eligible.copy(lastRequestAt = now + Duration.ofDays(200), requestCount = 1)))
    }

    @Test
    fun onlyAsksAnInstallFromPlay() = assertFalse(asks(eligible.copy(fromPlay = false)))

    @Test
    fun theWindowIsSevenLocalDaysWithToday() {
        val zone = ZoneId.of("Asia/Kolkata")
        // 01:00 on 20 June in India.
        val clock = Clock.fixed(Instant.parse("2026-06-19T19:30:00Z"), zone)

        assertEquals(Instant.parse("2026-06-13T18:30:00Z"), blockWindowStart(clock))
    }

    @Test
    fun countsDifferentLocalDays() {
        val times = listOf("2026-06-18T01:00:00Z", "2026-06-18T23:30:00Z", "2026-06-19T23:00:00Z").map(Instant::parse)

        assertEquals(2, blockDays(times, ZoneOffset.UTC))
        assertEquals(3, blockDays(times, ZoneOffset.ofHours(1)))
        assertEquals(0, blockDays(emptyList(), ZoneOffset.UTC))
    }
}
