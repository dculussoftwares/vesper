package com.dculus.vesper.core.model

import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals

class LocalDateTest {
    private val utc = ZoneId.of("UTC")

    private fun device(offset: Int?) =
        LinkedDevice("d", "n", "m", null, null, true, null, emptyList(), emptyList(), null, utcOffsetMins = offset)

    @Test
    fun aPhoneAheadOfTheParentIsAlreadyOnTheNextDay() {
        val now = Instant.parse("2026-10-17T20:00:00Z")
        assertEquals(LocalDate.of(2026, 10, 18), device(300).localDate(now, utc))
        assertEquals(LocalDate.of(2026, 10, 17), device(0).localDate(now, utc))
    }

    @Test
    fun aPhoneBehindTheParentIsStillOnThePreviousDay() {
        val now = Instant.parse("2026-10-18T02:00:00Z")
        assertEquals(LocalDate.of(2026, 10, 17), device(-300).localDate(now, utc))
        assertEquals(LocalDate.of(2026, 10, 18), device(0).localDate(now, utc))
    }

    @Test
    fun midnightFallsOnTheChildsOwnClock() {
        // 23:59 and 00:00 at UTC+5:30 (IST) are 18:29 and 18:30 UTC.
        assertEquals(LocalDate.of(2026, 10, 17), device(330).localDate(Instant.parse("2026-10-17T18:29:00Z"), utc))
        assertEquals(LocalDate.of(2026, 10, 18), device(330).localDate(Instant.parse("2026-10-17T18:30:00Z"), utc))
    }

    @Test
    fun aMissingOffsetFallsBackToTheParentsZone() {
        val now = Instant.parse("2026-10-17T20:00:00Z")
        assertEquals(LocalDate.of(2026, 10, 17), device(null).localDate(now, utc))
        assertEquals(LocalDate.of(2026, 10, 18), device(null).localDate(now, ZoneId.of("Asia/Kolkata")))
        assertEquals(LocalDate.of(2026, 10, 17), (null as LinkedDevice?).localDate(now, utc))
    }

    @Test
    fun theOffsetFollowsDaylightSavingTime() {
        val summer = Instant.parse("2026-07-01T23:30:00Z")
        val winter = Instant.parse("2026-01-01T23:30:00Z")
        // New York is UTC-4 in July and UTC-5 in January: the same UTC clock time lands on the same local day, but
        // the offset the phone reports is what decides, so a changed offset moves the day.
        assertEquals(LocalDate.of(2026, 7, 1), device(-240).localDate(summer, utc))
        assertEquals(LocalDate.of(2026, 1, 1), device(-300).localDate(winter, utc))
        assertEquals(LocalDate.of(2026, 7, 2), device(-240).localDate(Instant.parse("2026-07-02T04:00:00Z"), utc))
        assertEquals(LocalDate.of(2026, 7, 1), device(-300).localDate(Instant.parse("2026-07-02T04:00:00Z"), utc))
    }
}
