package com.dculus.vesper.core.update

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Roborazzi baseline for the "Update required" screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h780dp-xxhdpi")
class UpdateRequiredScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun updateRequired() {
        composeRule.setContent { UpdateRequiredScreenPreview() }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/UpdateRequired.png")
    }
}
