package com.dculus.vesper.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class FormattersTest {
    @Test
    fun mmss() {
        listOf(
            0L to "0:00",
            -5L to "0:00",
            1L to "0:01",
            59_000L to "0:59",
            60_000L to "1:00",
            61_000L to "1:01",
            90_500L to "1:31",
            480 * 60_000L to "480:00",
        ).forEach { (ms, e) -> assertEquals(e, mmss(ms), "mmss($ms)") }
    }

    @Test
    fun hms() {
        listOf(
            0L to "00:00:00",
            -1L to "00:00:00",
            59_999L to "00:00:59",
            60_000L to "00:01:00",
            3_661_000L to "01:01:01",
            90 * 60_000L to "01:30:00",
            480 * 60_000L to "08:00:00",
        ).forEach { (ms, e) -> assertEquals(e, hms(ms), "hms($ms)") }
    }

    @Test
    fun durationsAreSplit() {
        assertEquals(DurationParts.Minutes(0), durationParts(0))
        assertEquals(DurationParts.Minutes(59), durationParts(59))
        assertEquals(DurationParts.Hours(1), durationParts(60))
        assertEquals(DurationParts.HoursMinutes(1, 1), durationParts(61))
        assertEquals(DurationParts.Hours(8), durationParts(480))
    }

    @Test
    fun v5BigValue() {
        assertEquals(V5BigValue("45", inHours = false), v5BigValue(45))
        assertEquals(V5BigValue("1:30", inHours = true), v5BigValue(90))
        assertEquals(V5BigValue("1:05", inHours = true), v5BigValue(65))
        assertEquals(V5BigValue("2", inHours = true), v5BigValue(120))
    }
}
