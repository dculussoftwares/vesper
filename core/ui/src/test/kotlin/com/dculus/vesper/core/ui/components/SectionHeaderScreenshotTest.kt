package com.dculus.vesper.core.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Roborazzi baseline for the shared section header: plain, and with an action on the right. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h120dp-xhdpi")
class SectionHeaderScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun header() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
            ) { SectionHeaderPreview() }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/components/SectionHeader.png")
    }
}
