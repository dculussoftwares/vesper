package com.dculus.vesper.navigation

import android.content.Intent
import com.dculus.vesper.feature.insights.EXTRA_OPEN_INSIGHTS
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InsightsLinkTest {
    @Test
    fun `only the weekly summary's tap asks for Insights`() {
        assertTrue(Intent().putExtra(EXTRA_OPEN_INSIGHTS, true).asksForInsights())
        assertFalse(Intent().asksForInsights())
        assertFalse((null as Intent?).asksForInsights())
    }
}
