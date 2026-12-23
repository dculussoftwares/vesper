package com.dculus.vesper.widget

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

private val SMALL = DpSize(110.dp, 110.dp)
private val MEDIUM = DpSize(280.dp, 120.dp)

private val STATE =
    WidgetState(
        breakEndsAt = null,
        screenTime = ScreenTimeUi(totalMins = 85, goalMins = 180),
        limits = listOf(LimitRowUi("a", "Instagram", 0, 0), LimitRowUi("b", "YouTube", 2, 12)),
    )

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WidgetContentTest {
    private fun show(
        state: WidgetState,
        size: DpSize,
        check: androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext<Context>())
        setAppWidgetSize(size)
        provideComposable { WidgetContent(state, Intent(), Intent()) }
        check()
    }

    @Test
    fun `medium shows screen time, the limits and Take a break`() =
        show(STATE, MEDIUM) {
            onNode(hasText("1h 25m")).assertExists()
            onNode(hasText("of 3h goal")).assertExists()
            onNode(hasText("Take a break")).assertExists()
            onNode(hasText("YouTube and 2 more")).assertExists()
            onNode(hasContentDescription("Instagram: Used up")).assertExists()
            onNode(hasContentDescription("Screen time today: 1h 25m of a 3h goal")).assertExists()
        }

    @Test
    fun `small leaves the limits out`() =
        show(STATE, SMALL) {
            onNode(hasText("1h 25m")).assertExists()
            onNode(hasText("Instagram")).assertDoesNotExist()
        }

    @Test
    fun `a running break replaces the button with its end`() =
        show(STATE.copy(breakEndsAt = Instant.parse("2026-12-23T15:40:00Z")), SMALL) {
            onNode(hasText("Break until")).assertExists()
            onNode(hasText("Take a break")).assertDoesNotExist()
        }

    @Test
    fun `says what is missing without usage access`() =
        show(STATE.copy(screenTime = null, limits = emptyList()), MEDIUM) {
            onNode(hasText("Allow usage access to see screen time")).assertExists()
            onNode(hasText("No time limits today")).assertDoesNotExist()
        }

    @Test
    fun `says so when no limit counts today`() =
        show(STATE.copy(limits = emptyList()), MEDIUM) {
            onNode(hasText("No time limits today")).assertExists()
        }
}
