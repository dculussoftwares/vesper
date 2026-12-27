package com.dculus.vesper.feature.onboarding

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.testing.FakeAccountProfileRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import kotlin.test.assertEquals

/** The permissions screen opened after onboarding: its own buttons, and nothing counted as onboarding. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class PermissionSetupRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val permissions = FakePermissionsRepository()
    private var finished = 0

    private fun route(
        now: Permissions,
        setup: Boolean = true,
    ) {
        permissions.state.value = now
        val viewModel =
            PermissionsViewModel(
                permissions,
                FakeSettingsRepository(),
                FakeAccountProfileRepository(),
                Clock.systemUTC(),
                object : Analytics {
                    override fun track(
                        event: String,
                        properties: Map<String, Any?>,
                    ) {
                        events += event
                    }
                },
            )
        composeRule.setContent {
            PermissionsRoute(onFinish = { _, _ -> finished++ }, setup = setup, viewModel = viewModel)
        }
    }

    private val none = Permissions(usage = false, accessibility = false, overlay = false, notifications = false)

    @Test
    fun withNothingGrantedItOffersNotNowAndCountsNoOnboarding() {
        route(none)
        composeRule.onNodeWithText("Continue for now").assertDoesNotExist()
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).assertIsNotEnabled()
        composeRule.onNodeWithText("Not now").performScrollTo().performClick()
        assertEquals(1, finished)
        assertEquals(emptyList(), events)
    }

    @Test
    fun accessibilityAloneIsEnoughToBeDone() {
        route(none.copy(accessibility = true))
        composeRule.onNodeWithText("Start using Vesper").assertDoesNotExist()
        composeRule.onNodeWithTag(PERMS_SKIP_TAG).assertDoesNotExist()
        composeRule
            .onNodeWithText("Done")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, finished)
        assertEquals(emptyList(), events)
    }

    @Test
    fun onboardingStillCountsItsEnd() {
        route(none, setup = false)
        composeRule.onNodeWithText("Continue for now").performScrollTo().performClick()
        assertEquals(listOf(AnalyticsEvents.ONBOARDING_COMPLETED), events)
    }
}
