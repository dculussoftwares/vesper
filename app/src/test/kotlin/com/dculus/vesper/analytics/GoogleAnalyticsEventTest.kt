package com.dculus.vesper.analytics

import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GoogleAnalyticsEventTest {
    @Test
    fun `app names never go to Google`() {
        assertNull(GoogleAnalyticsEvent.params(AnalyticsEvents.APP_USAGE_DAILY, mapOf(Props.PACKAGE to "com.a")))
        assertNull(GoogleAnalyticsEvent.params(AnalyticsEvents.BLOCKED_APP_DAILY, mapOf(Props.PACKAGE to "com.a")))
        assertEquals(
            mapOf<String, Any>(Props.APP_COUNT to 2L),
            GoogleAnalyticsEvent.params(
                AnalyticsEvents.BLOCK_CREATED,
                mapOf(
                    Props.APPS to "com.a,com.b",
                    Props.PACKAGE to "com.a",
                    Props.CATEGORIES to "social",
                    Props.APP_COUNT to 2,
                ),
            ),
        )
    }

    @Test
    fun `screens use Google's own parameter name`() {
        assertEquals(
            mapOf<String, Any>("screen_name" to "Home"),
            GoogleAnalyticsEvent.params(AnalyticsEvents.SCREEN_VIEW, mapOf(Props.SCREEN to "Home")),
        )
    }

    @Test
    fun `values are numbers or short text and nulls are dropped`() {
        val params =
            GoogleAnalyticsEvent.params(
                AnalyticsEvents.BLOCK_CREATED,
                mapOf("enabled" to true, "minutes" to 45L, "reason" to "x".repeat(150), "none" to null),
            )
        assertEquals(mapOf<String, Any>("enabled" to "true", "minutes" to 45L, "reason" to "x".repeat(100)), params)
    }
}
