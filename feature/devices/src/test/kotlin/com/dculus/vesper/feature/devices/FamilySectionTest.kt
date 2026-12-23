package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.sync.DeviceApp
import com.dculus.vesper.core.ui.theme.VesperTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h1600dp-xxhdpi")
class FamilySectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) =
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme { Box(Modifier.width(360.dp).height(1000.dp)) { content() } }
            }
        }

    private fun section(state: FamilyUiState) = show { LazyColumn { familyItems(state) {} } }

    @Test
    fun anOldKidsAppAsksForAnUpdateAndOffersNothing() {
        section(FamilyUiState("Aarav's phone", supported = false, limits = FamilyLimits()))
        composeRule.onNodeWithText("Update Vesper Kids on Aarav's phone to use this.").assertIsDisplayed()
        composeRule.onNodeWithTag(FAMILY_GIVE_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(FAMILY_DAILY_TAG).assertDoesNotExist()
    }

    @Test
    fun showsOffAndUsedUpAndOffline() {
        section(FamilyUiState("Aarav's phone", offline = true, limits = FamilyLimits(dailyMins = 60), todayMins = 75))
        composeRule.onNodeWithText("1h a day · used up for today").assertIsDisplayed()
        composeRule.onNodeWithText("Off").assertIsDisplayed()
        composeRule.onNodeWithText("Aarav's phone is offline. Changes apply when it's back.").assertIsDisplayed()
    }

    @Test
    fun givingTimeNeedsAnAppWhenThereIsNoDailyLimit() {
        val given = mutableListOf<Pair<Int, String?>>()
        show {
            GiveTimeSheet(hasDailyLimit = false, apps = listOf(DeviceApp("a.yt", "YouTube"))) { mins, app ->
                given += mins to app?.pkg
            }
        }
        composeRule.onNodeWithTag(familyGiveTag(15)).assertIsNotEnabled()
        composeRule.onNodeWithTag(familyTargetTag("a.yt")).performClick()
        composeRule.onNodeWithTag(familyGiveTag(30)).performClick()
        assertEquals(listOf<Pair<Int, String?>>(30 to "a.yt"), given)
    }

    @Test
    fun theDailyLimitCanBeSavedOrTurnedOff() {
        val saved = mutableListOf<Int?>()
        show {
            androidx.compose.foundation.layout
                .Column { DailyLimitSheet(current = 90) { saved += it } }
        }
        composeRule.onNodeWithTag(FAMILY_SAVE_TAG).performClick()
        composeRule.onNodeWithTag(FAMILY_TURN_OFF_TAG).performClick()
        assertEquals(listOf(90, null), saved)
    }
}
