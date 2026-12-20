@file:Suppress("TooManyFunctions", "MagicNumber")

package com.dculus.vesper.feature.account

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.permissions.OemAutostart
import com.dculus.vesper.core.blocking.permissions.PRIVACY_URL
import com.dculus.vesper.core.blocking.permissions.PermissionIntents
import com.dculus.vesper.core.blocking.permissions.PhoneAccessibilityDisclosure
import com.dculus.vesper.core.blocking.permissions.RestrictedSettingsSheet
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.sync.AuthUser
import com.dculus.vesper.core.ui.components.BatteryGuidanceSheet
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.LocalTabBarPadding
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import com.dculus.vesper.core.blocking.R as BlockingR

internal const val ACCOUNT_SIGN_IN_TAG = "account_sign_in"
internal const val ACCOUNT_SIGN_OUT_TAG = "account_sign_out"
internal const val ACCOUNT_DELETE_TAG = "account_delete"
internal const val ACCOUNT_BACK_TAG = "account_back"
internal const val ACCOUNT_CHILD_PHONE_TAG = "account_child_phone"
internal const val ACCOUNT_CHILD_PHONE_CONFIRM_TAG = "account_child_phone_confirm"
internal const val ACCOUNT_OSS_TAG = "account_oss"
internal const val ACCOUNT_GLOW_TAG = "account_warning_glow"
internal const val ACCOUNT_TIMER_TAG = "account_app_timer"
internal const val ACCOUNT_SHARE_STATS_TAG = "account_share_stats"

internal const val GITHUB_URL = "https://github.com/dculussoftwares/vesper"
internal const val LICENSE_URL = "https://github.com/dculussoftwares/vesper/blob/main/LICENSE"

private val OffLed = Color(0xFF3A3E35)

/** The rows of the health list, in display order. */
internal enum class HealthRow(
    val tag: String,
) {
    Usage("usage"),
    Accessibility("accessibility"),
    Overlay("overlay"),
    Notifications("notifications"),
    Battery("battery"),

    /** Shown only while battery use is "Restricted" (an alarm, not a permission to grant). */
    Background("background"),

    /** Shown only on phone makers with an autostart screen (see `OemAutostart`). */
    KeepRunning("keep_running"),
    Engine("engine"),
}

/** The rows to show: [HealthRow.Background] and [HealthRow.KeepRunning] only when they apply. */
internal fun visibleHealthRows(
    state: AccountUiState,
    showKeepRunning: Boolean,
): List<HealthRow> =
    HealthRow.entries.filter {
        when (it) {
            HealthRow.Background -> state.permissions.backgroundRestricted
            HealthRow.KeepRunning -> showKeepRunning
            else -> true
        }
    }

internal fun healthTag(row: HealthRow) = "account_health_${row.tag}"

internal fun HealthRow.isOn(state: AccountUiState): Boolean =
    when (this) {
        HealthRow.Usage -> state.permissions.usage
        HealthRow.Accessibility -> state.permissions.accessibilityWorking
        HealthRow.Overlay -> state.permissions.overlay
        HealthRow.Notifications -> state.permissions.notifications
        HealthRow.Battery -> state.permissions.batteryUnrestricted
        HealthRow.Background, HealthRow.KeepRunning -> false
        HealthRow.Engine -> state.engine.running
    }

@Composable
internal fun AccountRoute(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onDeleteFinish: (message: String) -> Unit,
    viewModel: AccountViewModel = hiltViewModel(),
    onUseAsChildPhone: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deleteState by viewModel.delete.collectAsStateWithLifecycle()
    val deletedMessage = stringResource(R.string.account_deleted_toast)
    val currentOnDeleteFinish by rememberUpdatedState(onDeleteFinish)
    LaunchedEffect(deleteState.deleted) {
        if (deleteState.deleted) {
            viewModel.deleteHandled()
            currentOnDeleteFinish(deletedMessage)
        }
    }
    val context = LocalContext.current
    var disclosureVisible by rememberSaveable { mutableStateOf(false) }
    var restrictedVisible by rememberSaveable { mutableStateOf(false) }
    var agreeJob by remember { mutableStateOf<Job?>(null) }
    val consentFailed = stringResource(BlockingR.string.perms_disclosure_save_failed)
    var batteryVisible by rememberSaveable { mutableStateOf(false) }
    var licencesVisible by rememberSaveable { mutableStateOf(false) }
    var childPhoneVisible by rememberSaveable { mutableStateOf(false) }
    val version = remember(context) { context.versionName() }
    val scope = rememberCoroutineScope()
    val logEmpty = stringResource(R.string.account_share_log_empty)
    AccountScreen(
        state = state,
        version = version,
        onBack = onBack,
        onSignIn = onSignIn,
        showKeepRunning = remember { OemAutostart.appliesTo(Build.MANUFACTURER) },
        onWarningGlowChange = viewModel::setWarningGlow,
        onAppTimerChange = viewModel::setAppTimer,
        onShareStatsChange = viewModel::setShareStats,
        onUseAsChildPhone = onUseAsChildPhone?.let { { childPhoneVisible = true } },
        onFix = { row ->
            when (row) {
                HealthRow.Usage -> {
                    context.open(PermissionIntents.usageAccess())
                }

                HealthRow.Overlay -> {
                    context.open(PermissionIntents.overlay(context.packageName))
                }

                // Never straight to Settings: the disclosure comes first, also for a service that died. Play wants it
                // before every send to Accessibility settings, and the earlier agreement may be old.
                HealthRow.Accessibility -> {
                    disclosureVisible = true
                }

                HealthRow.Notifications -> {
                    context.open(PermissionIntents.notificationSettings(context.packageName))
                }

                HealthRow.Battery -> {
                    batteryVisible = true
                }

                HealthRow.Background -> {
                    context.open(PermissionIntents.appInfo(context.packageName))
                }

                HealthRow.KeepRunning -> {
                    OemAutostart.openOrAppInfo(context, Build.MANUFACTURER)
                }

                // Stopped means nothing can see the foreground app: Usage access or Display over other apps is off.
                HealthRow.Engine -> {
                    if (!state.permissions.usage) {
                        context.open(PermissionIntents.usageAccess())
                    } else {
                        context.open(PermissionIntents.overlay(context.packageName))
                    }
                }
            }
        },
        onOpenUrl = { context.open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
        onLicences = { licencesVisible = true },
        onSignOut = viewModel::signOut,
        onDeleteAccount = viewModel::startDelete,
        // Shown wherever the app keeps the log (every build of the phone app): the person shares it with us.
        onShareLog =
            if (BlockingLog.isEnabled(context)) {
                {
                    scope.launch {
                        val log = withContext(Dispatchers.IO) { BlockingLog.tail() }
                        context.shareBlockingLog(logHeader(version, state) + (log ?: logEmpty))
                    }
                }
            } else {
                null
            },
    )
    DeleteAccountSheet(
        state = deleteState,
        onConfirm = viewModel::confirmDelete,
        onCancel = viewModel::cancelDelete,
        onPassword = viewModel::reauthenticateWithPassword,
        onGoogle = { viewModel.reauthenticateWithGoogle(context) },
    )
    PhoneAccessibilityDisclosure(
        visible = disclosureVisible,
        onAgree = {
            // One agreement at a time; "No thanks" cancels a pending one so Settings never opens after it.
            if (agreeJob?.isActive != true) {
                agreeJob =
                    scope.launch {
                        if (viewModel.recordAccessibilityConsent()) {
                            disclosureVisible = false
                            if (viewModel.needsRestrictedSettingsGuidance()) {
                                restrictedVisible = true
                            } else {
                                context.open(PermissionIntents.accessibility())
                            }
                        } else {
                            Toast.makeText(context, consentFailed, Toast.LENGTH_LONG).show()
                        }
                    }
            }
        },
        onDismiss = {
            agreeJob?.cancel()
            disclosureVisible = false
        },
        onPrivacyPolicy = { context.open(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) },
    )
    RestrictedSettingsSheet(
        visible = restrictedVisible,
        onDismiss = { restrictedVisible = false },
        onOpenAppInfo = {
            restrictedVisible = false
            context.open(PermissionIntents.appInfo(context.packageName))
        },
        onOpenAccessibility = {
            restrictedVisible = false
            context.open(PermissionIntents.accessibility())
        },
    )
    BatteryGuidanceSheet(
        visible = batteryVisible,
        onDismiss = { batteryVisible = false },
        onOpenBatterySettings = { context.open(PermissionIntents.batteryOptimizationSettings()) },
        onOpenGuide = { context.open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
    )
    LicencesSheet(visible = licencesVisible, onDismiss = { licencesVisible = false })
    if (onUseAsChildPhone != null) {
        UseAsChildPhoneSheet(
            visible = childPhoneVisible,
            signedIn = state.user != null,
            onDismiss = { childPhoneVisible = false },
            onConfirm = {
                childPhoneVisible = false
                onUseAsChildPhone()
            },
        )
    }
}

/** Switching to a child's phone signs this account out and clears the blocks made here, so it is asked first. */
@Composable
private fun UseAsChildPhoneSheet(
    visible: Boolean,
    signedIn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    V5BottomSheet(visible = visible, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                stringResource(R.string.account_child_phone_sheet_title),
                style = VesperTheme.type.heading,
                color = VesperTheme.colors.ink,
            )
            Text(
                stringResource(
                    if (signedIn) {
                        R.string.account_child_phone_sheet_body_signed_in
                    } else {
                        R.string.account_child_phone_sheet_body
                    },
                ),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
            )
            PillButton(
                text = stringResource(R.string.account_child_phone_sheet_confirm),
                onClick = onConfirm,
                size = PillButtonSize.Sheet,
                modifier = Modifier.fillMaxWidth().testTag(ACCOUNT_CHILD_PHONE_CONFIRM_TAG),
            )
            PillButton(
                text = stringResource(R.string.account_child_phone_sheet_cancel),
                onClick = onDismiss,
                variant = PillButtonVariant.Text,
                size = PillButtonSize.Medium,
            )
        }
    }
}

private fun Context.versionName(): String =
    runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""

/** What the log alone does not say: app and Android version, phone model, and the permission state right now. */
private fun logHeader(
    version: String,
    state: AccountUiState,
): String {
    val p = state.permissions
    return "Vesper $version, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
        "${Build.MANUFACTURER} ${Build.MODEL}\n" +
        "Engine ${state.engine.mode}; usage=${p.usage} overlay=${p.overlay} accessibility=${p.accessibility} " +
        "notifications=${p.notifications} battery-unrestricted=${p.batteryUnrestricted} " +
        "accessibility-running=${p.accessibilityRunning} background-restricted=${p.backgroundRestricted}\n\n"
}

/** Shares the newest blocking log lines as text (no file provider needed). */
private fun Context.shareBlockingLog(log: String) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.account_share_log_subject))
            .putExtra(Intent.EXTRA_TEXT, log)
    open(Intent.createChooser(send, getString(R.string.account_share_log_chooser)))
}

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Timber.w(e, "No activity for %s", intent.action)
    }
}

@Composable
internal fun AccountScreen(
    state: AccountUiState,
    version: String,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onFix: (HealthRow) -> Unit,
    onOpenUrl: (String) -> Unit,
    onLicences: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier,
    onShareLog: (() -> Unit)? = null,
    showKeepRunning: Boolean = false,
    onWarningGlowChange: (Boolean) -> Unit = {},
    onAppTimerChange: (Boolean) -> Unit = {},
    onShareStatsChange: (Boolean) -> Unit = {},
    onUseAsChildPhone: (() -> Unit)? = null,
) {
    V5Screen(darkContent = false, modifier = modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .v5StatusBarPadding(8.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, bottom = 30.dp + LocalTabBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val back = stringResource(R.string.account_back)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(V5Icons.back, back, onBack, Modifier.testTag(ACCOUNT_BACK_TAG))
                Text(
                    stringResource(R.string.account_title),
                    style = VesperTheme.type.title,
                    color = VesperTheme.colors.ink,
                )
            }
            if (state.authLoaded) V5ProfileHeader(state.user, onSignIn) else LoadingSpinner()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.account_system_check),
                    Modifier.padding(horizontal = 4.dp),
                    style = VesperTheme.type.label,
                    color = VesperTheme.colors.textSecondary,
                )
                V5Card(Modifier.fillMaxWidth(), padding = 0.dp) {
                    visibleHealthRows(state, showKeepRunning).forEach { row -> V5HealthItem(row, state, onFix) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.account_preferences),
                    Modifier.padding(horizontal = 4.dp),
                    style = VesperTheme.type.label,
                    color = VesperTheme.colors.textSecondary,
                )
                V5Card(Modifier.fillMaxWidth()) {
                    V5ToggleRow(
                        title = stringResource(R.string.account_warning_glow),
                        subtitle = stringResource(R.string.account_warning_glow_hint),
                        checked = state.warningGlow,
                        onCheckedChange = onWarningGlowChange,
                        modifier = Modifier.testTag(ACCOUNT_GLOW_TAG),
                    )
                    V5ToggleRow(
                        title = stringResource(R.string.account_app_timer),
                        subtitle = stringResource(R.string.account_app_timer_hint),
                        checked = state.appTimer,
                        onCheckedChange = onAppTimerChange,
                        modifier = Modifier.padding(top = 16.dp).testTag(ACCOUNT_TIMER_TAG),
                    )
                    V5ToggleRow(
                        title = stringResource(R.string.account_share_stats),
                        subtitle = stringResource(R.string.account_share_stats_hint),
                        checked = state.shareStats,
                        onCheckedChange = onShareStatsChange,
                        modifier = Modifier.padding(top = 16.dp).testTag(ACCOUNT_SHARE_STATS_TAG),
                    )
                }
            }
            V5Card(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.account_oss_blurb),
                    style = VesperTheme.type.body,
                    color = VesperTheme.colors.textSecondary,
                )
                V5LinkRow(stringResource(R.string.account_link_github)) { onOpenUrl(GITHUB_URL) }
                V5LinkRow(stringResource(R.string.account_link_license)) { onOpenUrl(LICENSE_URL) }
                V5LinkRow(stringResource(R.string.account_link_oss), ACCOUNT_OSS_TAG, onLicences)
                V5LinkRow(stringResource(R.string.account_link_privacy)) { onOpenUrl(PRIVACY_URL) }
                if (version.isNotEmpty()) {
                    Text(
                        stringResource(R.string.account_version, version),
                        style = VesperTheme.type.label,
                        color = VesperTheme.colors.textSecondary,
                    )
                }
            }
            if (onShareLog != null) {
                PillButton(
                    stringResource(R.string.account_share_log),
                    onShareLog,
                    Modifier.fillMaxWidth(),
                    PillButtonVariant.Secondary,
                )
            }
            if (onUseAsChildPhone != null) {
                PillButton(
                    stringResource(R.string.account_child_phone),
                    onUseAsChildPhone,
                    Modifier.fillMaxWidth().testTag(ACCOUNT_CHILD_PHONE_TAG),
                    PillButtonVariant.Secondary,
                )
            }
            if (state.user != null) {
                PillButton(
                    stringResource(R.string.account_sign_out),
                    onSignOut,
                    Modifier.fillMaxWidth().testTag(ACCOUNT_SIGN_OUT_TAG),
                    PillButtonVariant.Secondary,
                    loading = state.signingOut,
                )
                PillButton(
                    stringResource(R.string.account_delete),
                    onDeleteAccount,
                    Modifier.fillMaxWidth().testTag(ACCOUNT_DELETE_TAG),
                    PillButtonVariant.Text,
                    PillButtonSize.Medium,
                    textColor = VesperTheme.colors.destructive,
                )
            }
        }
    }
}

@Composable
private fun V5ProfileHeader(
    user: AuthUser?,
    onSignIn: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(26.dp)).background(
                    if (user != null) VesperTheme.colors.ink else VesperTheme.colors.track,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    user?.initial() ?: "?",
                    style = VesperTheme.type.heading,
                    color =
                        if (user !=
                            null
                        ) {
                            VesperTheme.colors.onGradient
                        } else {
                            VesperTheme.colors.textSecondary
                        },
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (user != null) {
                    Text(
                        user.shownName() ?: "",
                        style = VesperTheme.type.cardTitle,
                        color = VesperTheme.colors.ink,
                    )
                    user.email?.let {
                        Text(
                            it,
                            style = VesperTheme.type.body,
                            color = VesperTheme.colors.textSecondary,
                        )
                    }
                } else {
                    Text(
                        stringResource(R.string.account_not_signed_in),
                        style = VesperTheme.type.cardTitle,
                        color = VesperTheme.colors.ink,
                    )
                    Text(
                        stringResource(R.string.account_not_signed_in_hint),
                        style = VesperTheme.type.body,
                        color = VesperTheme.colors.textSecondary,
                    )
                }
            }
        }
        if (user == null) {
            PillButton(
                stringResource(R.string.account_sign_in),
                onSignIn,
                Modifier.fillMaxWidth().testTag(ACCOUNT_SIGN_IN_TAG),
            )
        }
    }
}

/** The one line under a row's title, for the rows that need an explanation. */
internal fun healthHint(
    row: HealthRow,
    state: AccountUiState,
): Int? =
    when {
        row == HealthRow.Accessibility && state.permissions.accessibilityStuck -> {
            R.string.account_hint_accessibility_stuck
        }

        row == HealthRow.Background -> {
            R.string.account_hint_background
        }

        row == HealthRow.KeepRunning -> {
            R.string.account_hint_keep_running
        }

        else -> {
            null
        }
    }

private fun engineLabel(mode: EngineMode): Int =
    when (mode) {
        EngineMode.ACCESSIBILITY -> R.string.account_engine_running_fast
        EngineMode.STANDARD -> R.string.account_engine_running_standard
        EngineMode.OFF -> R.string.account_engine_stopped
    }

@Composable
private fun V5HealthItem(
    row: HealthRow,
    state: AccountUiState,
    onFix: (HealthRow) -> Unit,
) {
    val on = row.isOn(state)
    val title =
        stringResource(
            when (row) {
                HealthRow.Usage -> R.string.account_perm_usage
                HealthRow.Accessibility -> R.string.account_perm_accessibility
                HealthRow.Overlay -> R.string.account_perm_overlay
                HealthRow.Notifications -> R.string.account_perm_notifications
                HealthRow.Battery -> R.string.account_perm_battery
                HealthRow.Background -> R.string.account_perm_background
                HealthRow.KeepRunning -> R.string.account_perm_keep_running
                HealthRow.Engine -> R.string.account_perm_engine
            },
        )
    val cta =
        stringResource(
            when {
                row == HealthRow.Engine -> engineLabel(state.engine.mode)

                on -> R.string.account_cta_on

                // Switched on in Settings but dead: that is a fault, and switching it off and on fixes it.
                row == HealthRow.Accessibility && state.permissions.accessibilityStuck -> R.string.account_cta_restart

                // Accessibility only makes blocking faster: off is not a fault.
                row == HealthRow.Accessibility -> R.string.account_cta_optional

                row == HealthRow.KeepRunning -> R.string.account_cta_open

                row == HealthRow.Battery || row == HealthRow.Background -> R.string.account_cta_fix

                else -> R.string.account_cta_allow
            },
        )
    // The engine row only explains (and offers a fix) when the service is off; a running engine is inert.
    val actionable = !on
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color = if (on) VesperTheme.colors.success else VesperTheme.colors.hairline, glow = on)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = VesperTheme.type.bodyL.copy(fontSize = 15.sp), color = VesperTheme.colors.ink)
            healthHint(row, state)?.let {
                Text(stringResource(it), style = VesperTheme.type.body, color = VesperTheme.colors.textSecondary)
            }
        }
        Box(
            Modifier
                .testTag(healthTag(row))
                .clip(RoundedCornerShape(22.dp))
                .background(if (on) VesperTheme.colors.onlineBackground else VesperTheme.colors.ink)
                .clickable(enabled = actionable, role = Role.Button) { onFix(row) }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                cta.uppercase(),
                style = VesperTheme.type.label.copy(fontSize = 12.sp),
                color = if (on) VesperTheme.colors.onlineText else VesperTheme.colors.onGradient,
            )
        }
    }
}

@Composable
private fun V5ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = VesperTheme.type.bodyL.copy(fontSize = 15.sp), color = VesperTheme.colors.ink)
            Text(subtitle, style = VesperTheme.type.label, color = VesperTheme.colors.textSecondary)
        }
        V5Toggle(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun V5LinkRow(
    text: String,
    tag: String? = null,
    onClick: () -> Unit,
) {
    Text(
        text,
        Modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(top = 10.dp),
        style = VesperTheme.type.bodyL.copy(fontSize = 15.sp),
        color = VesperTheme.colors.ink,
    )
}

@Composable
internal fun LicencesSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    V5BottomSheet(visible = visible, onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.account_oss_title),
                style = VesperTheme.type.heading,
                color = VesperTheme.colors.ink,
            )
            Text(
                stringResource(R.string.account_oss_body),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
            )
            Text(
                stringResource(R.string.account_oss_list),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.ink,
            )
            PillButton(
                text = stringResource(R.string.account_oss_close),
                onClick = onDismiss,
                variant = PillButtonVariant.Secondary,
                size = PillButtonSize.Compact,
            )
        }
    }
}

@Preview(widthDp = 360, heightDp = 780)
@Composable
internal fun AccountScreenPreview() {
    VesperTheme {
        AccountScreen(
            state =
                AccountUiState(
                    user = AuthUser("u", "alex@example.com", "Alex"),
                    permissions =
                        Permissions(
                            usage = true,
                            accessibility = false,
                            overlay = true,
                            notifications = true,
                        ),
                ),
            version = "1.0.0",
            onBack = {},
            onSignIn = {},
            onFix = {},
            onOpenUrl = {},
            onLicences = {},
            onSignOut = {},
            onDeleteAccount = {},
        )
    }
}
