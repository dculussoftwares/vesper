package com.dculus.vesper.analytics

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class ConsentScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `both answers are one tap and the promise is on screen`() {
        val answers = mutableListOf<String>()
        composeRule.setContent { ConsentScreen(onShare = { answers += "share" }, onDecline = { answers += "decline" }) }
        composeRule.onNodeWithText("We never sell your data. No usage stats are sent until you say yes.").assertExists()
        composeRule.onNodeWithTag(CONSENT_SHARE_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(CONSENT_DECLINE_TAG).performScrollTo().performClick()
        assertEquals(listOf("share", "decline"), answers)
    }
}
