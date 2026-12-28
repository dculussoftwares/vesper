package com.dculus.vesper.feature.devices

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class LinkAddScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun offersToScanOrToTypeTheCode() {
        var scans = 0
        var enters = 0
        composeRule.setContent {
            LinkAddScreen(
                state = LinkAddState.SignedIn,
                onBack = {},
                onScan = { scans++ },
                onSignIn = {},
                onEnterCode = { enters++ },
            )
        }
        composeRule.onNodeWithText("You're together").assertIsDisplayed()
        composeRule.onNodeWithText("They send it to you").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/LinkAdd.png")
        composeRule.onNodeWithTag(LINK_ADD_SCAN_TAG).performClick()
        composeRule.onNodeWithTag(LINK_ADD_ENTER_TAG).performClick()
        assertEquals(1, scans)
        assertEquals(1, enters)
    }
}
