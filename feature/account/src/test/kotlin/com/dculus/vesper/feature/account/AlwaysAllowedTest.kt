package com.dculus.vesper.feature.account

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.cash.turbine.test
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.usage.InstalledAppsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlwaysAllowedTest {
    @get:Rule
    val compose = createComposeRule()

    private val changes = mutableListOf<Pair<String, Boolean>>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun show() {
        compose.setContent {
            VesperTheme {
                Column {
                    AlwaysAllowedContent(
                        apps =
                            listOf(
                                AllowedAppUi("maps", "Maps", allowed = true),
                                AllowedAppUi("music", "Music", allowed = false),
                            ),
                        onAllowedChange = { pkg, allowed -> changes += pkg to allowed },
                        onDone = {},
                    )
                }
            }
        }
    }

    @Test
    fun eachAppHasASwitchThatReportsTheChange() {
        show()
        compose.onNodeWithTag(alwaysAllowedTag("maps")).assertIsOn()
        compose.onNodeWithTag(alwaysAllowedTag("music")).assertIsOff().performClick()
        assertEquals(listOf("music" to true), changes)
    }

    @Test
    fun searchNarrowsTheListAndSaysWhenNothingMatches() {
        show()
        compose.onNode(hasSetTextAction()).performTextInput("mus")
        compose.onNodeWithTag(alwaysAllowedTag("maps")).assertDoesNotExist()
        compose.onNodeWithTag(alwaysAllowedTag("music")).assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("zzz")
        compose.onNodeWithText("No apps match \"muszzz\".").assertExists()
    }

    @Test
    fun appsThatAreNeverBlockedAreNotListedAndTheChoiceIsStored() =
        runTest {
            val settings = FakeSettingsRepository()
            val installed =
                object : InstalledAppsRepository {
                    override fun observeLaunchableApps() =
                        flowOf(listOf(AppInfo("clock", "Clock"), AppInfo("maps", "Maps")))
                }
            val viewModel = AlwaysAllowedViewModel(installed, { setOf("clock") }, settings)
            viewModel.apps.test {
                var item = awaitItem()
                if (item == null) item = awaitItem()
                assertEquals(listOf(AllowedAppUi("maps", "Maps", allowed = false)), item)
                viewModel.setAllowed("maps", true)
                assertEquals(listOf(AllowedAppUi("maps", "Maps", allowed = true)), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(setOf("maps"), settings.alwaysAllowedApps.first())
        }
}
