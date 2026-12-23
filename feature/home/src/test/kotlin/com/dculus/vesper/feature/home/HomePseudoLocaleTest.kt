package com.dculus.vesper.feature.home

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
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
@Config(sdk = [34], qualifiers = "en-rXA-w360dp-h1500dp-xhdpi")
class HomePseudoLocaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeWithEverything() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Fails if the build stops generating the pseudolocale, which would make this test prove nothing.
        assertNotEquals("Screen time today", context.getString(R.string.home_hero_title))
        val state =
            homeState(
                blocks = blockRows(cycleBlock(), limitBlock(), scheduleBlock(enabled = true)),
                devices = listOf(device(alerts = 1, request = true)),
            )
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme { HomeScreen(state, { BreakUi.Idle }, Taps().actions()) }
            }
        }
        composeRule.onNodeWithTag(HOME_MANAGE_TAG).assertExists()
    }
}
