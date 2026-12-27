package com.dculus.vesper.feature.block

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.dculus.vesper.core.model.BlockTarget
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class BlockTemplateCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(state: BlockUiState) = composeRule.setContent { BlockScreen(state, BlockActions()) }

    @Test
    fun examModeIsOfferedForThisPhone() {
        show(BlockUiState())
        composeRule.onNodeWithText("Exam mode").assertIsDisplayed()
    }

    @Test
    fun examModeIsHiddenForAChildPhone() {
        val kid = device()
        val target = BlockTarget.Device(kid.id)
        show(BlockUiState(targets = listOf(TargetUi(target, kid, 0)), selected = target))
        composeRule.onNodeWithText("Mindful scrolling").assertIsDisplayed()
        composeRule.onNodeWithText("Exam mode").assertDoesNotExist()
    }
}
