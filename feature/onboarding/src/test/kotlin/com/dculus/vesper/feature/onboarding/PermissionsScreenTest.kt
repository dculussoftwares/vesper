package com.dculus.vesper.feature.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dculus.vesper.core.model.Permissions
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
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class PermissionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(content: @Composable () -> Unit) =
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) { content() }
        }

    private fun screen(
        permissions: Permissions,
        onAllow: (PermissionRow) -> Unit = {},
        onContinue: () -> Unit = {},
        copy: PermissionsCopy = PermissionsCopy(),
    ) = show { PermissionsScreen(permissions, onAllow, onContinue, copy = copy) }

    @Test
    fun twoOfThree() {
        screen(Permissions(usage = true, accessibility = false, overlay = true, notifications = false))
        composeRule.onNodeWithText("2 of 3 allowed").assertIsDisplayed()
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).assertIsNotEnabled()
        composeRule.onNodeWithText("Continue for now").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/Permissions.png")
    }

    @Test
    fun threeRequiredPermissionsAreEnoughWithoutAccessibility() {
        var continued = 0
        screen(
            Permissions(usage = true, accessibility = false, overlay = true, notifications = true),
            onContinue = { continued++ },
        )
        composeRule.onNodeWithText("Start using Vesper").assertIsDisplayed()
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).assertIsEnabled().performClick()
        assertEquals(1, continued)
        // Accessibility stays on offer as an optional upgrade.
        composeRule.onNodeWithTag(permsAllowTag(PermissionRow.Accessibility)).assertExists()
        composeRule.onNodeWithText("Optional · Block apps faster").assertExists()
    }

    @Test
    fun accessibilityDoesNotCountTowardsTheRequiredRows() {
        screen(Permissions(usage = false, accessibility = true, overlay = false, notifications = false))
        composeRule.onNodeWithText("0 of 3 allowed").assertIsDisplayed()
    }

    @Test
    fun kidsDoNotNeedAccessibility() {
        val kids = PermissionsCopy(accessibilityWhy = R.string.perms_accessibility_why_kids)
        screen(Permissions(usage = true, accessibility = false, overlay = true, notifications = true), copy = kids)
        composeRule.onNodeWithText("Three switches,\nthen you're set").assertIsDisplayed()
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).assertIsEnabled()
        composeRule.onNodeWithTag(permsAllowTag(PermissionRow.Accessibility)).assertExists()
        composeRule.onNodeWithText("Optional · Faster, more reliable blocking").assertExists()
    }

    @Test
    fun theOptionalAccessibilityRowIsLast() {
        assertEquals(PermissionRow.Accessibility, displayRows.last())
        assertEquals(3, requiredCount)
    }

    @Test
    fun allSet() {
        screen(Permissions(usage = true, accessibility = true, overlay = true, notifications = true))
        composeRule.onNodeWithText("Start using Vesper").assertIsDisplayed()
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).assertIsEnabled()
        composeRule.onAllNodesWithText("Continue for now").assertCountEquals(0)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/PermissionsAllSet.png")
    }

    @Test
    fun rowsShowTheirReasons() {
        screen(Permissions(usage = false, accessibility = false, overlay = false, notifications = false))
        composeRule.onNodeWithText("Three switches,\nthen you're set").assertIsDisplayed()
        composeRule
            .onNodeWithText("Android needs these to block apps. Your data stays on this phone.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("0 of 3 allowed").assertIsDisplayed()
        listOf(
            "Usage access" to "See how long each app is used",
            "Accessibility" to "Optional · Block apps faster",
            "Display over other apps" to "Show the block screen on top",
            "Notifications" to "Tell you when a block starts or ends",
        ).forEach { (title, why) ->
            composeRule.onNodeWithText(title).assertIsDisplayed()
            composeRule.onNodeWithText(why).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Allow $title").assertIsDisplayed()
        }
    }

    @Test
    fun grantedRowsAnnounceThemselves() {
        screen(Permissions(usage = true, accessibility = false, overlay = false, notifications = false))
        composeRule.onNodeWithContentDescription("Usage access allowed").assertIsDisplayed()
    }

    @Test
    fun largeFontKeepsEverythingReachable() {
        composeRule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit
                        .Density(density.density, fontScale = 1.3f),
            ) {
                PermissionsScreen(
                    Permissions(usage = false, accessibility = false, overlay = false, notifications = false),
                    {},
                    {},
                )
            }
        }
        composeRule.onNodeWithTag(permsAllowTag(PermissionRow.Notifications)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(PERMS_SKIP_TAG).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun allowReportsTheRowAndGrantedRowsAreInert() {
        val tapped = mutableListOf<PermissionRow>()
        screen(
            Permissions(usage = true, accessibility = false, overlay = false, notifications = false),
            onAllow = { tapped += it },
        )
        composeRule.onNodeWithTag(permsAllowTag(PermissionRow.Usage)).performClick()
        composeRule.onNodeWithTag(permsAllowTag(PermissionRow.Overlay)).performClick()
        assertEquals(listOf(PermissionRow.Overlay), tapped)
    }

    @Test
    fun continueForNowLeavesWithFewerThanThree() {
        var continued = 0
        screen(Permissions(usage = false, accessibility = false, overlay = false, notifications = false), onContinue = {
            continued++
        })
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).performClick()
        assertEquals(0, continued)
        composeRule.onNodeWithTag(PERMS_SKIP_TAG).performClick()
        assertEquals(1, continued)
    }

    @Test
    fun startUsingFinishesWithAllThree() {
        var continued = 0
        screen(Permissions(usage = true, accessibility = true, overlay = true, notifications = true), onContinue = {
            continued++
        })
        composeRule.onNodeWithTag(PERMS_CONTINUE_TAG).performClick()
        assertEquals(1, continued)
    }

    @Test
    fun aDeadAccessibilityServiceIsNotAllowedAndSaysHowToFixIt() {
        val stuck =
            Permissions(
                usage = true,
                accessibility = true,
                overlay = true,
                notifications = true,
                accessibilityRunning = false,
            )
        assertEquals(false, PermissionRow.Accessibility.isGranted(stuck))
        screen(stuck)
        composeRule
            .onNodeWithText("Stopped working. Turn Vesper off and on again in Accessibility settings.")
            .assertIsDisplayed()
    }
}
