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
class LinkRequestScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var continues = 0
    private var dismisses = 0
    private var signIns = 0

    private fun show(
        state: LinkAddState,
        token: String = "K7QM2XPD",
    ) = composeRule.setContent {
        LinkRequestScreen(state, token, { dismisses++ }, { continues++ }, { signIns++ })
    }

    @Test
    fun showsTheCodeAndClaimsOnlyOnContinue() {
        show(LinkAddState.SignedIn)
        composeRule.onNodeWithText("K7QM-2XPD").assertIsDisplayed()
        composeRule.onNodeWithText("Only continue if your child sent you this code.").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/LinkRequest.png")
        assertEquals(0, continues)
        composeRule.onNodeWithTag(LINK_REQUEST_CONTINUE_TAG).performClick()
        composeRule.onNodeWithTag(LINK_REQUEST_DISMISS_TAG).performClick()
        assertEquals(1, continues)
        assertEquals(1, dismisses)
    }

    @Test
    fun anOlderTokenIsNotShown() {
        show(LinkAddState.SignedIn, token = "abcdefghijklmnopqrstuv")
        composeRule.onNodeWithText("abcdefghijklmnopqrstuv").assertDoesNotExist()
        composeRule.onNodeWithTag(LINK_REQUEST_CONTINUE_TAG).assertIsDisplayed()
    }

    @Test
    fun signedOutSignsInFirst() {
        show(LinkAddState.SignedOut)
        composeRule.onNodeWithTag(LINK_REQUEST_CONTINUE_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(LINK_REQUEST_SIGN_IN_TAG).performClick()
        assertEquals(1, signIns)
    }
}
