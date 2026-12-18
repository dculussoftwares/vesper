package com.dculus.vesper.feature.account

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.blocking.permissions.PERMS_DISCLOSURE_AGREE_TAG
import com.dculus.vesper.core.blocking.permissions.PERMS_DISCLOSURE_NO_TAG
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.sync.FakeAccountDeletionRepository
import com.dculus.vesper.core.sync.FakeAuthRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The Accessibility row opens the shared onboarding disclosure; consent is recorded before Settings opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xxhdpi")
class AccountRouteDisclosureTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val settings = FakeSettingsRepository()
    private val application get() = shadowOf(ApplicationProvider.getApplicationContext<Application>())

    private fun route() {
        val permissions = Permissions(usage = true, accessibility = false, overlay = true, notifications = true)
        val repository =
            object : PermissionsRepository {
                override fun observe(): Flow<Permissions> = MutableStateFlow(permissions)

                override fun current() = permissions

                override fun needsRestrictedSettingsGuidance() = false
            }
        val auth = FakeAuthRepository()
        val viewModel =
            AccountViewModel(
                auth,
                repository,
                EngineHealthMonitor(Clock.systemUTC()),
                FakeAccountDeletionRepository(auth) {},
                settings,
                Clock.systemUTC(),
            )
        composeRule.setContent { AccountRoute(onBack = {}, onSignIn = {}, onDeleteFinish = {}, viewModel = viewModel) }
        composeRule.onNodeWithTag(healthTag(HealthRow.Accessibility)).performScrollTo().performClick()
    }

    @Test
    fun accessibilityOpensTheSharedDisclosureWithoutOpeningSettings() {
        route()
        listOf(
            "Accessibility access",
            "What it reads",
            "Which app is on screen.",
            "Why",
            "To block an app the moment it opens.",
            "Never",
            "Your messages, passwords or typing. What it learns is never sold.",
            "Turn it off anytime in Android Settings.",
        ).forEach { composeRule.onNodeWithText(it).assertExists() }
        // The sheet's link plus the Account page's own.
        composeRule.onAllNodesWithText("Privacy policy").assertCountEquals(2)
        assertNull(application.nextStartedActivity)
    }

    @Test
    fun agreeRecordsTheConsentThenOpensAccessibilitySettings() {
        route()
        composeRule.onNodeWithTag(PERMS_DISCLOSURE_AGREE_TAG).performClick()
        composeRule.waitForIdle()
        assertNotNull(runBlocking { settings.settings.first().accessibilityConsentAt })
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, application.nextStartedActivity?.action)
    }

    @Test
    fun noThanksRecordsNothingAndOpensNothing() {
        route()
        composeRule.onNodeWithTag(PERMS_DISCLOSURE_NO_TAG).performClick()
        composeRule.waitForIdle()
        assertNull(runBlocking { settings.settings.first().accessibilityConsentAt })
        assertNull(application.nextStartedActivity)
    }
}
