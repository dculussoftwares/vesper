package com.dculus.vesper.core.blocking.screen

import android.view.WindowManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class OverlayCutoutTest {
    private fun cutoutMode() = WindowManager.LayoutParams().apply { drawIntoCutout() }.layoutInDisplayCutoutMode

    @Test
    @Config(sdk = [30])
    fun android11AndLaterAlwaysDrawIntoTheCutout() {
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, cutoutMode())
    }

    @Test
    @Config(sdk = [29])
    fun android10UsesShortEdges() {
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, cutoutMode())
    }
}
