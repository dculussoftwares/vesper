package com.dculus.vesper.feature.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dculus.vesper.core.blocking.engine.EngineHealth
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.permissions.PRIVACY_URL
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.sync.AuthUser
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xxhdpi")
class AccountScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val allOn =
        Permissions(
            usage = true,
            accessibility = true,
            overlay = true,
            notifications = true,
            batteryUnrestricted = true,
        )
    private val user = AuthUser("u", "alex@example.com", "Alex")

    private fun show(
        state: AccountUiState,
        onFix: (HealthRow) -> Unit = {},
        onSignIn: () -> Unit = {},
        onSignOut: () -> Unit = {},
        onOpenUrl: (String) -> Unit = {},
        onDeleteAccount: () -> Unit = {},
        showKeepRunning: Boolean = false,
        onGetKids: (() -> Unit)? = null,
        onAddWidget: (() -> Unit)? = null,
    ) = composeRule.setContent {
        Themed {
            AccountScreen(
                state,
                "1.0.0",
                {},
                onSignIn,
                onFix,
                onOpenUrl,
                {},
                onSignOut,
                onDeleteAccount,
                showKeepRunning = showKeepRunning,
                onGetKids = onGetKids,
                onAddWidget = onAddWidget,
            )
        }
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalInspectionMode provides true) { VesperTheme { content() } }
    }

    @Test
    fun offersTheVesperKidsListing() {
        var opened = 0
        show(AccountUiState(null, allOn, EngineHealth(mode = EngineMode.STANDARD)), onGetKids = { opened++ })
        composeRule.onNodeWithTag(ACCOUNT_GET_KIDS_TAG).performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun offersTheWidgetOnlyWhereTheLauncherCanPinIt() {
        var added = 0
        show(AccountUiState(user, allOn, EngineHealth(mode = EngineMode.STANDARD)), onAddWidget = { added++ })
        composeRule.onNodeWithTag(ACCOUNT_ADD_WIDGET_TAG).performScrollTo().performClick()
        assertEquals(1, added)
    }

    @Test
    fun noWidgetRowOnAnOlderLauncher() {
        show(AccountUiState(user, allOn, EngineHealth(mode = EngineMode.STANDARD)))
        composeRule.onNodeWithTag(ACCOUNT_ADD_WIDGET_TAG).assertDoesNotExist()
    }

    @Test
    fun signedIn() {
        show(AccountUiState(user, allOn, EngineHealth(serviceBound = true, mode = EngineMode.ACCESSIBILITY)))
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithText("alex@example.com").assertIsDisplayed()
        composeRule.onNodeWithTag(ACCOUNT_SIGN_OUT_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(ACCOUNT_DELETE_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/AccountSignedIn.png")
    }

    @Test
    fun skipped() {
        var signIn = 0
        show(
            AccountUiState(
                null,
                allOn,
                EngineHealth(serviceBound = true, mode = EngineMode.ACCESSIBILITY),
            ),
            onSignIn = {
                signIn++
            },
        )
        composeRule.onNodeWithText("Not signed in").assertIsDisplayed()
        composeRule.onNodeWithTag(ACCOUNT_SIGN_IN_TAG).performClick()
        assertEquals(1, signIn)
        composeRule.onNodeWithTag(ACCOUNT_SIGN_OUT_TAG).assertDoesNotExist()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/AccountSkipped.png")
    }

    @Test
    fun permissionMissing() {
        val fixed = mutableListOf<HealthRow>()
        show(
            AccountUiState(user, allOn.copy(accessibility = false), EngineHealth(serviceBound = false)),
            onFix = { fixed += it },
        )
        composeRule.onNodeWithTag(healthTag(HealthRow.Usage)).performClick()
        composeRule.onNodeWithTag(healthTag(HealthRow.Accessibility)).performClick()
        assertEquals(listOf(HealthRow.Accessibility), fixed)
        composeRule.onNodeWithText("STOPPED").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/AccountPermissionMissing.png")
    }

    @Test
    fun accessibilityOffIsOptionalNotAFaultWhenTheStandardEngineRuns() {
        show(AccountUiState(user, allOn.copy(accessibility = false), EngineHealth(mode = EngineMode.STANDARD)))
        composeRule.onNodeWithText("STANDARD").assertIsDisplayed()
        composeRule.onNodeWithText("OPTIONAL").assertIsDisplayed()
    }

    @Test
    fun aDeadAccessibilityServiceIsAFaultWithARestartHint() {
        val fixed = mutableListOf<HealthRow>()
        show(
            AccountUiState(user, allOn.copy(accessibilityRunning = false), EngineHealth(mode = EngineMode.STANDARD)),
            onFix = { fixed += it },
        )
        composeRule.onNodeWithText("RESTART").assertIsDisplayed()
        composeRule
            .onNodeWithText("Stopped working. Turn Vesper off and on again in Accessibility settings.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag(healthTag(HealthRow.Accessibility)).performClick()
        assertEquals(listOf(HealthRow.Accessibility), fixed)
    }

    @Test
    fun theExtraRowsAreHiddenUnlessTheyApply() {
        val state = AccountUiState(user, allOn)
        assertEquals(false, HealthRow.Background in visibleHealthRows(state, showKeepRunning = false))
        assertEquals(false, HealthRow.KeepRunning in visibleHealthRows(state, showKeepRunning = false))
        val restricted = state.copy(permissions = allOn.copy(backgroundRestricted = true))
        assertEquals(true, HealthRow.Background in visibleHealthRows(restricted, showKeepRunning = true))
        assertEquals(true, HealthRow.KeepRunning in visibleHealthRows(restricted, showKeepRunning = true))
    }

    @Test
    fun restrictedBackgroundHasAFixThatOpensAppInfo() {
        val fixed = mutableListOf<HealthRow>()
        show(
            AccountUiState(user, allOn.copy(backgroundRestricted = true), EngineHealth(mode = EngineMode.STANDARD)),
            onFix = { fixed += it },
        )
        composeRule
            .onNodeWithText(
                "Battery use is set to Restricted. Choose Unrestricted in App info.",
            ).assertIsDisplayed()
        composeRule.onNodeWithTag(healthTag(HealthRow.Background)).performClick()
        assertEquals(listOf(HealthRow.Background), fixed)
    }

    @Test
    fun makersWithAnAutostartScreenGetAKeepRunningRow() {
        val fixed = mutableListOf<HealthRow>()
        show(AccountUiState(user, allOn), onFix = { fixed += it }, showKeepRunning = true)
        composeRule.onNodeWithText("Keep Vesper running").assertIsDisplayed()
        composeRule.onNodeWithTag(healthTag(HealthRow.KeepRunning)).performClick()
        assertEquals(listOf(HealthRow.KeepRunning), fixed)
    }

    @Test
    fun fastModeIsNamedWhenAccessibilityRuns() {
        show(AccountUiState(user, allOn, EngineHealth(serviceBound = true, mode = EngineMode.ACCESSIBILITY)))
        composeRule.onNodeWithText("FAST").assertIsDisplayed()
    }

    @Test
    fun linksAndSignOutReport() {
        val urls = mutableListOf<String>()
        var out = 0
        var deleted = 0
        show(
            AccountUiState(user, allOn),
            onOpenUrl = { urls += it },
            onSignOut = { out++ },
            onDeleteAccount = { deleted++ },
        )
        composeRule.onNodeWithText("Source on GitHub").performScrollTo().performClick()
        composeRule.onNodeWithText("Privacy policy").performScrollTo().performClick()
        composeRule.onNodeWithTag(ACCOUNT_SIGN_OUT_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(ACCOUNT_DELETE_TAG).performScrollTo().performClick()
        assertEquals(listOf(GITHUB_URL, PRIVACY_URL), urls)
        assertEquals(1, out)
        assertEquals(1, deleted)
    }
}
