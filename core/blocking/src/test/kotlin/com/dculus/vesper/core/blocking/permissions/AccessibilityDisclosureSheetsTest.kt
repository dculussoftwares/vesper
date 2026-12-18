package com.dculus.vesper.core.blocking.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class AccessibilityDisclosureSheetsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(content: @Composable () -> Unit) =
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) { content() }
        }

    @Test
    fun disclosureNoThanksNeverAgrees() {
        var agreed = 0
        var dismissed = 0
        show {
            PhoneAccessibilityDisclosure(
                visible = true,
                onAgree = { agreed++ },
                onDismiss = { dismissed++ },
                onPrivacyPolicy = {},
            )
        }
        composeRule.onNodeWithTag(PERMS_DISCLOSURE_NO_TAG).performClick()
        assertEquals(0, agreed)
        assertEquals(1, dismissed)
    }

    @Test
    fun disclosureShowsTheFinalCopyAndAgreeReports() {
        var agreed = 0
        show {
            PhoneAccessibilityDisclosure(
                visible = true,
                onAgree = { agreed++ },
                onDismiss = {},
                onPrivacyPolicy = {},
            )
        }
        listOf(
            "Accessibility access",
            "What it reads",
            "Which app is on screen.",
            "Why",
            "To block an app the moment it opens.",
            "Never",
            "Your messages, passwords or typing. What it learns is never sold.",
            "Agree and open Settings",
            "No thanks",
            "Turn it off anytime in Android Settings.",
            "Privacy policy",
        ).forEach { composeRule.onNodeWithText(it).assertExists() }
        composeRule.onNodeWithTag(PERMS_DISCLOSURE_AGREE_TAG).performClick()
        assertEquals(1, agreed)
    }

    @Test
    fun restrictedSettingsSheetOffersAppInfoAndAccessibility() {
        var appInfo = 0
        var accessibility = 0
        show {
            RestrictedSettingsSheet(
                visible = true,
                onDismiss = {},
                onOpenAppInfo = { appInfo++ },
                onOpenAccessibility = { accessibility++ },
            )
        }
        composeRule.onNodeWithText("Allow restricted settings").assertExists()
        composeRule.onNodeWithText("App info → ⋮ → Allow restricted settings").assertExists()
        composeRule.onNodeWithTag(PERMS_RESTRICTED_APP_INFO_TAG).performClick()
        composeRule.onNodeWithTag(PERMS_RESTRICTED_ACCESSIBILITY_TAG).performClick()
        assertEquals(1, appInfo)
        assertEquals(1, accessibility)
    }
}
