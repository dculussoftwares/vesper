package com.dculus.vesper.core.analytics

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class AnalyticsBucketsTest {
    @Test
    fun `rounds to the nearest 5 and never below 0`() {
        assertEquals(
            listOf(0L, 0L, 0L, 5L, 5L, 10L, 185L),
            listOf(-3L, 0L, 2L, 3L, 7L, 8L, 183L).map(AnalyticsBuckets::nearest5),
        )
    }

    @Test
    fun `counts become coarse labels`() {
        assertEquals(
            listOf("0", "1", "2", "3-5", "3-5", "6-10", "11+"),
            listOf(0, 1, 2, 3, 5, 10, 11).map(AnalyticsBuckets::count),
        )
    }

    @Test
    fun `days since install become coarse labels`() {
        assertEquals(
            listOf("0", "1", "2-7", "8-30", "31-90", "91+"),
            listOf(0L, 1L, 7L, 30L, 90L, 91L).map(AnalyticsBuckets::days),
        )
    }

    @Test
    fun `NoAnalytics is declined and does nothing`() =
        runBlocking {
            NoAnalytics.track("x", mapOf("a" to 1))
            NoAnalytics.grant()
            assertEquals(AnalyticsConsent.DECLINED, NoAnalytics.consent.first())
        }
}
