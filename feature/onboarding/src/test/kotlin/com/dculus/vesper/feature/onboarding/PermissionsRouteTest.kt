package com.dculus.vesper.feature.onboarding

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.blocking.permissions.PERMS_DISCLOSURE_AGREE_TAG
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.testing.FakeAccountProfileRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import kotlin.test.assertNull

/** The Allow button of the Accessibility row never sends the person to Settings before the disclosure. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class PermissionsRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun route(permissions: Permissions) {
        val repository =
            object : PermissionsRepository {
                override fun observe(): Flow<Permissions> = MutableStateFlow(permissions)

                override fun current() = permissions

                override fun needsRestrictedSettingsGuidance() = false
            }
        val viewModel =
            PermissionsViewModel(
                repository,
                FakeSettingsRepository(),
                FakeAccountProfileRepository(),
                Clock.systemUTC(),
            )
        composeRule.setContent { PermissionsRoute(onFinish = { _, _ -> }, viewModel = viewModel) }
    }

    private fun allowAccessibility() =
        composeRule.onNodeWithTag(permsAllowTag(PermissionRow.Accessibility)).performScrollTo().performClick()

    @Test
    fun freshGrantShowsTheDisclosureFirst() {
        route(Permissions(usage = true, accessibility = false, overlay = true, notifications = true))
        allowAccessibility()
        composeRule.onNodeWithTag(PERMS_DISCLOSURE_AGREE_TAG).assertExists()
        assertNull(shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity)
    }

    @Test
    fun aDeadServiceShowsTheDisclosureBeforeAccessibilitySettings() {
        route(
            Permissions(
                usage = true,
                accessibility = true,
                overlay = true,
                notifications = true,
                accessibilityRunning = false,
            ),
        )
        // The "turn it off and on again" hint stays on the card.
        composeRule
            .onNodeWithText("Stopped working. Turn Vesper off and on again in Accessibility settings.")
            .assertExists()
        allowAccessibility()
        composeRule.onNodeWithTag(PERMS_DISCLOSURE_AGREE_TAG).assertExists()
        assertNull(shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity)
    }
}
