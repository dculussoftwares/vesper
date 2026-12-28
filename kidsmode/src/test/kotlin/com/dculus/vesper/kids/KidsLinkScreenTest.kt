package com.dculus.vesper.kids

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1200dp-xxhdpi")
class KidsLinkScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsTheCopyTheQrAndTheCountdown() {
        composeRule.setContent { KidsLinkScreen(KidsLinkState.Waiting("K7QM2XPD", "14:52"), {}) }
        composeRule.onNodeWithText("Vesper Kids").assertIsDisplayed()
        composeRule.onNodeWithText("Link to\nyour parent").assertIsDisplayed()
        composeRule.onNodeWithText("They scan it, or you send it to them.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("QR code for the parent to scan").assertIsDisplayed()
        composeRule.onNodeWithText("Link code").assertIsDisplayed()
        composeRule.onNodeWithText("K7QM-2XPD").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("K 7 Q M 2 X P D").assertIsDisplayed()
        composeRule.onNodeWithText("Code expires in 14:52").assertIsDisplayed()
    }

    @Test
    fun sendingOpensTheShareSheetWithTheLinkAndCode() {
        composeRule.setContent { KidsLinkScreen(KidsLinkState.Waiting("K7QM2XPD", "14:52"), {}) }
        composeRule.onNodeWithText("Send to my parent").performClick()
        val chooser = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity

        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals(
            "Link my phone in Vesper. Open this on your phone: https://vesper.dculus.com/l#K7QM2XPD\n" +
                "Or enter the code K7QM-2XPD. It works for 15 minutes.",
            send?.getStringExtra(Intent.EXTRA_TEXT),
        )
    }

    @Test
    fun showsASpinnerWhileTheCodeIsMade() {
        composeRule.setContent { KidsLinkScreen(KidsLinkState.Loading, {}) }
        composeRule.onNodeWithTag(KIDS_LINK_LOADING_TAG).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("QR code for the parent to scan").assertDoesNotExist()
    }

    @Test
    fun aFailedCodeOffersRetry() {
        var retries = 0
        composeRule.setContent { KidsLinkScreen(KidsLinkState.Failed, { retries++ }) }
        composeRule.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
    }
}
