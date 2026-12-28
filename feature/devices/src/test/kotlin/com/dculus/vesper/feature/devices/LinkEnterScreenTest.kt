package com.dculus.vesper.feature.devices

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
class LinkEnterScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val codes = mutableListOf<String>()

    private fun type(text: String) {
        composeRule.setContent { LinkEnterScreen(onBack = {}, onCode = codes::add) }
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
    }

    @Test
    fun aTypedCodeIsNormalized() {
        type("k7qm-2xpd")
        composeRule.onRoot().captureRoboImage("src/test/screenshots/LinkEnter.png")
        composeRule.onNodeWithTag(LINK_ENTER_CONTINUE_TAG).performClick()
        assertEquals(listOf("K7QM2XPD"), codes)
    }

    @Test
    fun anythingElseSaysWhatACodeLooksLike() {
        type("K7QM")
        composeRule.onNodeWithTag(LINK_ENTER_CONTINUE_TAG).performClick()
        composeRule.onNodeWithText("That isn't a link code. It has 8 letters and numbers.").assertIsDisplayed()
        assertEquals(emptyList(), codes)
    }
}
