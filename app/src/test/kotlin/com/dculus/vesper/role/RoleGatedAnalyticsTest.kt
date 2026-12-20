package com.dculus.vesper.role

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals

class RoleGatedAnalyticsTest {
    private class Recorder :
        Analytics,
        AnalyticsConsentController {
        val calls = mutableListOf<String>()
        override val consent: Flow<AnalyticsConsent> = flowOf(AnalyticsConsent.GRANTED)

        override fun track(
            event: String,
            properties: Map<String, Any?>,
        ) {
            calls += "track:$event"
        }

        override suspend fun grant() {
            calls += "grant"
        }

        override suspend fun decline() {
            calls += "decline"
        }
    }

    @Test
    fun `a child phone tracks nothing and reads as declined`() =
        runBlocking {
            val real = Recorder()
            val gated = RoleGatedAnalytics(real, real, FakeRoleStore(AppRole.CHILD))
            gated.track("app_open")
            gated.grant()
            gated.decline()
            assertEquals(emptyList(), real.calls)
            assertEquals(AnalyticsConsent.DECLINED, gated.consent.first())
        }

    @Test
    fun `a parent phone passes everything through`() =
        runBlocking {
            val real = Recorder()
            val gated = RoleGatedAnalytics(real, real, FakeRoleStore(AppRole.PARENT))
            gated.track("app_open")
            gated.grant()
            assertEquals(listOf("track:app_open", "grant"), real.calls)
            assertEquals(AnalyticsConsent.GRANTED, gated.consent.first())
        }
}
