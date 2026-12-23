package com.dculus.vesper.kids

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.sync.KidsRule
import com.dculus.vesper.core.sync.KidsRuleType
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.kidsmode.R
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Kids home with en-XA text (longer and accented, as a translation is): it still draws. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rXA-w360dp-h1400dp-xhdpi")
class KidsPseudoLocaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun kidsHomeWithRules() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNotEquals("Today", context.getString(R.string.kids_home_today))
        val state =
            KidsHomeUiState(
                parentName = "Asha",
                todayMins = 72,
                rules =
                    listOf(
                        KidsRule("1", "Time limit", KidsRuleType.Limit, limitMins = 30),
                        KidsRule("2", "Scheduled block", KidsRuleType.Schedule, start = "08:00", end = "15:00"),
                    ),
                blockingOff = true,
            )
        composeRule.setContent {
            VesperTheme { KidsHomeScreen(state, {}, {}, {}, onTurnOnBlocking = {}, onShareLog = {}) }
        }
        composeRule.onNodeWithTag(KIDS_HOME_TODAY_TAG).assertExists()
    }
}
