package com.dculus.vesper.feature.block

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.ui.theme.VesperTheme
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The most crowded screens with en-XA text (longer and accented, as a translation is): they still draw. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rXA-w360dp-h1400dp-xhdpi")
class WizardPseudoLocaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(type: BlockType) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNotEquals("Set the rule", context.getString(R.string.block_wizard_step3_title))
        val state =
            WizardUiState(
                ready = true,
                step = WIZARD_STEP_RULES,
                draft = BlockDraft(type = type),
            )
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme { WizardScreen(state, WizardActions()) }
            }
        }
        composeRule.onNodeWithTag(WIZARD_SUMMARY_TAG).assertExists()
    }

    @Test
    fun limitRules() = show(BlockType.LIMIT)

    @Test
    fun cycleRules() = show(BlockType.CYCLE)

    @Test
    fun scheduleRules() = show(BlockType.SCHEDULE)
}
