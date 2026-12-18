package com.dculus.vesper.core.blocking.permissions

import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.dculus.vesper.core.blocking.R
import com.dculus.vesper.core.ui.components.ACCESSIBILITY_DISCLOSURE_AGREE_TAG
import com.dculus.vesper.core.ui.components.ACCESSIBILITY_DISCLOSURE_NO_TAG
import com.dculus.vesper.core.ui.components.AccessibilityDisclosure
import com.dculus.vesper.core.ui.components.AccessibilityDisclosureCopy
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.theme.VesperTheme

const val PERMS_RESTRICTED_APP_INFO_TAG = "perms_restricted_app_info"
const val PERMS_RESTRICTED_ACCESSIBILITY_TAG = "perms_restricted_accessibility"
const val PERMS_DISCLOSURE_AGREE_TAG = ACCESSIBILITY_DISCLOSURE_AGREE_TAG
const val PERMS_DISCLOSURE_NO_TAG = ACCESSIBILITY_DISCLOSURE_NO_TAG
const val PRIVACY_URL = "https://vesper.dculus.com/privacy"

/**
 * The words of the disclosure that differ between hosts (the phone app and the Kids app): the title and the three
 * body paragraphs of the Play disclosure. The labels, footer and buttons are shared.
 */
data class DisclosureWords(
    @StringRes val title: Int = R.string.perms_disclosure_title,
    @StringRes val reads: Int = R.string.perms_disclosure_reads,
    @StringRes val why: Int = R.string.perms_disclosure_why,
    @StringRes val never: Int = R.string.perms_disclosure_never,
)

/** The Play "prominent disclosure" for Accessibility, shown before every send to Accessibility settings. */
@Composable
fun PhoneAccessibilityDisclosure(
    visible: Boolean,
    onAgree: () -> Unit,
    onDismiss: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    words: DisclosureWords = DisclosureWords(),
) {
    val copy =
        AccessibilityDisclosureCopy(
            title = stringResource(words.title),
            readsLabel = stringResource(R.string.perms_disclosure_reads_label),
            reads = stringResource(words.reads),
            whyLabel = stringResource(R.string.perms_disclosure_why_label),
            why = stringResource(words.why),
            neverLabel = stringResource(R.string.perms_disclosure_never_label),
            never = stringResource(words.never),
            footer = stringResource(R.string.perms_disclosure_footer),
            privacyPolicy = stringResource(R.string.perms_disclosure_privacy),
            agree = stringResource(R.string.perms_disclosure_agree),
            noThanks = stringResource(R.string.perms_disclosure_no),
        )
    AccessibilityDisclosure(visible, copy, onAgree, onDismiss, onPrivacyPolicy)
}

/** Android 13+ "Allow restricted settings" guidance, shown after the disclosure and before Accessibility settings. */
@Suppress("ktlint:compose:modifier-missing-check") // a sheet: it has no place in the layout
@Composable
fun RestrictedSettingsSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    VesperTheme {
        V5BottomSheet(visible = visible, onDismiss = onDismiss) {
            Text(
                stringResource(R.string.perms_restricted_title),
                style = VesperTheme.type.heading,
                color = VesperTheme.colors.ink,
            )
            Text(
                stringResource(R.string.perms_restricted_body),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
            )
            PillButton(
                text = stringResource(R.string.perms_restricted_open_app_info),
                onClick = onOpenAppInfo,
                variant = PillButtonVariant.Primary,
                size = PillButtonSize.Sheet,
                modifier = Modifier.testTag(PERMS_RESTRICTED_APP_INFO_TAG),
            )
            PillButton(
                text = stringResource(R.string.perms_restricted_open_accessibility),
                onClick = onOpenAccessibility,
                variant = PillButtonVariant.Text,
                size = PillButtonSize.Medium,
                modifier = Modifier.testTag(PERMS_RESTRICTED_ACCESSIBILITY_TAG),
            )
        }
    }
}
