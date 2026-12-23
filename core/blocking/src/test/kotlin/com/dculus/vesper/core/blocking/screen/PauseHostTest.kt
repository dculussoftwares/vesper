package com.dculus.vesper.core.blocking.screen

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dculus.vesper.core.blocking.evaluator.BlockReason
import com.dculus.vesper.core.blocking.evaluator.Decision
import com.dculus.vesper.core.ui.theme.VesperTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PauseHostTest {
    @get:Rule val compose = createComposeRule()

    private val answers = mutableListOf<String>()

    @Test
    fun `the choices appear when the countdown ends`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // Inspection mode switches the endless breathing animation off.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme {
                    PauseHost(
                        request =
                            BlockRequest(
                                "com.example",
                                "Example",
                                Decision.Block(BlockReason.PAUSE, "p", null, 5),
                            ),
                        onDontOpen = { answers += "left" },
                        onOpen = { answers += "opened" },
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Take a breath").assertIsDisplayed()
        compose.onNodeWithText("Don't open").assertDoesNotExist()
        compose.onNodeWithContentDescription("Countdown started, 5 seconds.").assertExists()

        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("Do you still want to open Example?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Countdown finished.").assertExists()
        compose.onNodeWithText("Don't open").performClick()
        compose.onNodeWithText("Open Example").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("left", "opened"), answers)
    }
}
