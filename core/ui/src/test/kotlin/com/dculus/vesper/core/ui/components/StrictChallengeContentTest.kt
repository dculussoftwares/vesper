package com.dculus.vesper.core.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dculus.vesper.core.model.EmergencyState
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.ui.theme.VesperTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xhdpi")
class StrictChallengeContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private val owner = Owner()
    private var passed = 0

    private fun show(level: Strictness) {
        owner.registry.currentState = Lifecycle.State.RESUMED
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                VesperTheme {
                    Column {
                        StrictChallengeContent(level, EmergencyState.None, { passed++ }, {}, {}, {})
                    }
                }
            }
        }
    }

    private fun confirm() = composeRule.onNodeWithTag(STRICT_CONFIRM_TAG)

    private fun advance(seconds: Int) {
        composeRule.mainClock.advanceTimeBy(seconds * 1_000L)
        composeRule.waitForIdle()
    }

    @Test
    fun theCountdownRunsThirtySecondsAndLeavingStartsItAgain() {
        composeRule.mainClock.autoAdvance = false
        show(Strictness.WAIT)
        advance(21)
        confirm().assertIsNotEnabled()
        // Only every ten seconds is read out.
        composeRule.onNode(hasContentDescription("10 seconds left")).assertExists()

        composeRule.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
        advance(60)
        confirm().assertIsNotEnabled()
        composeRule.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        advance(15)
        confirm().assertIsNotEnabled()
        advance(16)
        confirm().assertIsEnabled().performClick()
        advance(1)
        assertEquals(1, passed)
    }

    @Test
    fun theSentenceHasToBeTypedAndPastingItDoesNothing() {
        show(Strictness.TYPE)
        confirm().assertIsNotEnabled()
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("I want to make this change")
        confirm().assertIsNotEnabled()
        field.performTextClearance()
        listOf("  i want ", "TO make ", "this ", "change ").forEach { field.performTextInput(it) }
        confirm().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(1, passed)
    }

    @Test
    fun aLockedBlockOffersOnlyKeepingItAndTheEmergencyUnlock() {
        show(Strictness.LOCKED)
        confirm().assertDoesNotExist()
        composeRule.onNodeWithTag(STRICT_CANCEL_TAG).assertExists()
        composeRule.onNodeWithText("Emergency unlock (5 minute wait)").assertExists()
    }

    @Test
    fun caseAndOuterSpacesDoNotMatter() {
        assertTrue(matchesSentence("  abc DEF ", "Abc def"))
        // A keyboard may send an accent as a mark of its own.
        assertTrue(matchesSentence("e\u0301 isso", "\u00E9 isso"))
        assertFalse(matchesSentence("abc  def", "abc def"))
    }
}
