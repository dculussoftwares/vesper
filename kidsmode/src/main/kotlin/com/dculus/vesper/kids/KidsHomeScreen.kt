package com.dculus.vesper.kids

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.permissions.OemAutostart
import com.dculus.vesper.core.blocking.permissions.PermissionIntents
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.sync.KidsRule
import com.dculus.vesper.core.sync.KidsRuleType
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.Numeral
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.StatusTag
import com.dculus.vesper.core.ui.components.StatusTagKind
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.daysLabel
import com.dculus.vesper.core.ui.text.blockDisplayName
import com.dculus.vesper.core.ui.text.formatStoredTime
import com.dculus.vesper.core.ui.text.usageDuration
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding
import com.dculus.vesper.kidsmode.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

internal const val KIDS_HOME_UNLINK_TAG = "kids_home_unlink"
internal const val KIDS_HOME_CONFIRM_TAG = "kids_home_unlink_confirm"
internal const val KIDS_HOME_KEEP_TAG = "kids_home_unlink_keep"
internal const val KIDS_HOME_ERROR_TAG = "kids_home_error"
internal const val KIDS_HOME_TODAY_TAG = "kids_home_today"
internal const val KIDS_HOME_RULES_LOADING_TAG = "kids_home_rules_loading"
internal const val KIDS_HOME_BLOCKING_OFF_TAG = "kids_home_blocking_off"
internal const val KIDS_HOME_TURN_ON_TAG = "kids_home_turn_on"
internal const val KIDS_HOME_SHARE_LOG_TAG = "kids_home_share_log"
internal const val KIDS_HOME_RESTRICTED_TAG = "kids_home_restricted"
internal const val KIDS_HOME_KEEP_RUNNING_TAG = "kids_home_keep_running"

/**
 * Kids: Home. [onDone] is called once with how the screen ended; the caller goes back to Link. [onTurnOnBlocking]
 * opens the permission setup, when no engine can block.
 */
@Composable
fun KidsHomeRoute(
    onDone: (outcome: HomeOutcome, parentName: String) -> Unit,
    modifier: Modifier = Modifier,
    onTurnOnBlocking: () -> Unit = {},
    viewModel: KidsHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnDone by rememberUpdatedState(onDone)
    val fallback = stringResource(R.string.kids_parent_fallback)
    LaunchedEffect(state.outcome) {
        state.outcome?.let { currentOnDone(it, state.parentName ?: fallback) }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logEmpty = stringResource(R.string.kids_share_log_empty)
    KidsHomeScreen(
        state = state,
        onUnlink = viewModel::askToUnlink,
        onConfirm = viewModel::confirmUnlink,
        onKeep = viewModel::dismissConfirm,
        onTurnOnBlocking = onTurnOnBlocking,
        modifier = modifier,
        showKeepRunning = remember { OemAutostart.appliesTo(Build.MANUFACTURER) },
        onOpenAppInfo = { context.openSafely(PermissionIntents.appInfo(context.packageName)) },
        onOpenAutostart = { OemAutostart.openOrAppInfo(context, Build.MANUFACTURER) },
        // Shown wherever the app keeps the log (every build): the family shares it with us.
        onShareLog =
            if (BlockingLog.isEnabled(context)) {
                {
                    scope.launch {
                        val log = withContext(Dispatchers.IO) { BlockingLog.tail() }
                        val header = logHeader(context.versionName(), viewModel.permissionsLine())
                        context.shareBlockingLog(header + (log ?: logEmpty))
                    }
                }
            } else {
                null
            },
    )
}

private fun Context.versionName(): String =
    runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""

/** What the log alone does not say: app and Android version, phone model, and the permission state right now. */
private fun logHeader(
    version: String,
    permissions: String,
): String =
    "Vesper Kids $version, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
        "${Build.MANUFACTURER} ${Build.MODEL}\n$permissions\n\n"

/** Shares the newest blocking log lines as text (no file provider needed). */
private fun Context.shareBlockingLog(log: String) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.kids_share_log_subject))
            .putExtra(Intent.EXTRA_TEXT, log)
    try {
        startActivity(
            Intent
                .createChooser(
                    send,
                    getString(R.string.kids_share_log_chooser),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: ActivityNotFoundException) {
        Timber.w(e, "No activity to share the blocking log")
    }
}

@Composable
internal fun KidsHomeScreen(
    state: KidsHomeUiState,
    onUnlink: () -> Unit,
    onConfirm: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
    onTurnOnBlocking: () -> Unit = {},
    onShareLog: (() -> Unit)? = null,
    showKeepRunning: Boolean = false,
    onOpenAppInfo: () -> Unit = {},
    onOpenAutostart: () -> Unit = {},
) {
    V5Screen(darkContent = false, modifier = modifier) {
        val colors = VesperTheme.colors
        val type = VesperTheme.type
        val parent = state.parentName ?: stringResource(R.string.kids_parent_fallback)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .v5StatusBarPadding(extra = 14.dp)
                .v5NavigationBarPadding(extra = 24.dp)
                .padding(horizontal = VesperTheme.spacing.gap14),
            verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap14),
        ) {
            if (state.blockingOff) BlockingOffCard(parent, state.accessibilityStuck, onTurnOnBlocking)
            if (state.backgroundRestricted) {
                NoticeCard(
                    title = R.string.kids_home_restricted_title,
                    body = stringResource(R.string.kids_home_restricted_body, parent),
                    button = R.string.kids_home_restricted_open,
                    tag = KIDS_HOME_RESTRICTED_TAG,
                    onClick = onOpenAppInfo,
                )
            }
            if (showKeepRunning) {
                NoticeCard(
                    title = R.string.kids_home_keep_running_title,
                    body = stringResource(R.string.kids_home_keep_running_body),
                    button = R.string.kids_home_keep_running_open,
                    tag = KIDS_HOME_KEEP_RUNNING_TAG,
                    onClick = onOpenAutostart,
                )
            }
            TodayHero(state.todayMins)
            NoticePreview(parent)
            if (state.family.hasAnything) KidsFamilyCard(parent, state.family, state.todayMins)
            Text(
                stringResource(R.string.kids_home_rules, parent).uppercase(LocalConfiguration.current.locales[0]),
                style = type.label,
                color = colors.textSecondary,
                modifier = Modifier.padding(start = VesperTheme.spacing.gap6, top = VesperTheme.spacing.gap6),
            )
            if (state.rulesLoading) {
                LoadingSpinner(Modifier.testTag(KIDS_HOME_RULES_LOADING_TAG))
            } else if (state.rules.isEmpty() && !state.lockedByParent && !state.family.hasAnything) {
                Text(
                    stringResource(R.string.kids_home_no_rules, parent),
                    style = type.body,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = VesperTheme.spacing.gap6),
                )
            }
            if (state.lockedByParent) {
                Text(
                    stringResource(R.string.kids_home_locked, parent),
                    style = type.body,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = VesperTheme.spacing.gap6),
                )
            }
            state.rules.forEach { RuleRow(it) }
            state.error?.let { error ->
                Text(
                    stringResource(
                        if (error == UnlinkError.Network) R.string.kids_unlink_network else R.string.kids_unlink_failed,
                    ),
                    style = type.body,
                    color = colors.error,
                    modifier = Modifier.testTag(KIDS_HOME_ERROR_TAG),
                )
            }
            PillButton(
                text = stringResource(R.string.kids_home_unlink, parent),
                onClick = onUnlink,
                variant = PillButtonVariant.Secondary,
                size = PillButtonSize.Medium,
                enabled = !state.working,
                loading = state.working,
                modifier = Modifier.fillMaxWidth().testTag(KIDS_HOME_UNLINK_TAG),
            )
            onShareLog?.let { share ->
                PillButton(
                    text = stringResource(R.string.kids_share_log),
                    onClick = share,
                    variant = PillButtonVariant.Text,
                    size = PillButtonSize.Medium,
                    modifier = Modifier.fillMaxWidth().testTag(KIDS_HOME_SHARE_LOG_TAG),
                )
            }
        }
        V5BottomSheet(visible = state.confirming, onDismiss = onKeep) {
            Text(stringResource(R.string.kids_unlink_title, parent), style = type.heading, color = colors.ink)
            Text(stringResource(R.string.kids_unlink_body, parent), style = type.body, color = colors.textSecondary)
            PillButton(
                text = stringResource(R.string.kids_unlink_confirm),
                onClick = onConfirm,
                variant = PillButtonVariant.Secondary,
                size = PillButtonSize.Sheet,
                modifier = Modifier.fillMaxWidth().testTag(KIDS_HOME_CONFIRM_TAG),
            )
            PillButton(
                text = stringResource(R.string.kids_unlink_keep),
                onClick = onKeep,
                size = PillButtonSize.Sheet,
                modifier = Modifier.fillMaxWidth().testTag(KIDS_HOME_KEEP_TAG),
            )
        }
    }
}

/** Pink hero with today's total as dot-matrix `h:mm`; TalkBack reads the same words as before ("1h 12m"). */
@Composable
private fun TodayHero(todayMins: Int?) {
    GlowCard(
        gradient = V5Gradients.brand,
        modifier = Modifier.fillMaxWidth(),
        radius = 38.dp,
        padding = 22.dp,
    ) {
        Text(
            stringResource(R.string.kids_home_today).uppercase(LocalConfiguration.current.locales[0]),
            style = VesperTheme.type.label,
            color = VesperTheme.colors.onGradient,
        )
        if (todayMins != null) {
            Numeral(
                text = "${todayMins / 60}:${(todayMins % 60).toString().padStart(2, '0')}",
                contentDescription = duration(todayMins),
                fontSize = 81.sp,
                color = VesperTheme.colors.onGradient,
                modifier = Modifier.padding(top = 16.dp).testTag(KIDS_HOME_TODAY_TAG),
            )
        }
    }
}

/** What the always-on notification says, so the child can see what the parent's phone sees of this one. */
@Composable
private fun NoticePreview(parent: String) {
    val colors = VesperTheme.colors
    val type = VesperTheme.type
    V5Card(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(18.dp).background(colors.green, VesperTheme.shapes.tag),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.kids_home_notice_badge), style = type.tag, color = colors.onGradient)
            }
            Text(stringResource(R.string.kids_home_notice_app), style = type.body, color = colors.textSecondary)
        }
        Text(
            stringResource(R.string.kids_home_notice_title, parent),
            style = type.cardTitle,
            color = colors.ink,
            modifier = Modifier.padding(top = VesperTheme.spacing.gap6),
        )
        Text(
            stringResource(R.string.kids_home_notice_body, parent),
            style = type.body,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = VesperTheme.spacing.gap4),
        )
    }
}

/** Nothing can block on this phone: the parent's rules do nothing until a permission is turned on. */
@Composable
private fun BlockingOffCard(
    parent: String,
    accessibilityStuck: Boolean,
    onTurnOn: () -> Unit,
) {
    V5Card(Modifier.fillMaxWidth().testTag(KIDS_HOME_BLOCKING_OFF_TAG), padding = 16.dp) {
        StatusTag(StatusTagKind.ProtectionOff)
        Text(
            stringResource(R.string.kids_home_blocking_off_title),
            style = VesperTheme.type.cardTitle,
            color = VesperTheme.colors.ink,
            modifier = Modifier.padding(top = VesperTheme.spacing.gap8),
        )
        Text(
            stringResource(
                if (accessibilityStuck) {
                    R.string.kids_home_blocking_off_body_stuck
                } else {
                    R.string.kids_home_blocking_off_body
                },
                parent,
            ),
            style = VesperTheme.type.body,
            color = VesperTheme.colors.textSecondary,
            modifier = Modifier.padding(top = VesperTheme.spacing.gap4),
        )
        PillButton(
            text = stringResource(R.string.kids_home_blocking_off_turn_on),
            onClick = onTurnOn,
            size = PillButtonSize.Medium,
            modifier = Modifier.fillMaxWidth().padding(top = VesperTheme.spacing.gap14).testTag(KIDS_HOME_TURN_ON_TAG),
        )
    }
}

/** A rule the parent set, read-only: name and summary in a compact card. */
@Composable
private fun RuleRow(rule: KidsRule) {
    V5Card(Modifier.fillMaxWidth(), padding = 16.dp) {
        Text(
            LocalResources.current.blockDisplayName(rule.name),
            style = VesperTheme.type.cardTitle,
            color = VesperTheme.colors.ink,
        )
        Text(
            ruleSummary(rule),
            style = VesperTheme.type.body,
            color = VesperTheme.colors.textSecondary,
            modifier = Modifier.padding(top = VesperTheme.spacing.gap4),
        )
    }
}

@Composable
private fun ruleSummary(rule: KidsRule): String {
    val context = LocalContext.current
    return when (rule.type) {
        KidsRuleType.Limit -> {
            stringResource(
                if (rule.hourly) R.string.kids_rule_limit_hourly else R.string.kids_rule_limit_daily,
                rule.limitMins ?: 0,
            )
        }

        KidsRuleType.Cycle -> {
            stringResource(R.string.kids_rule_cycle, rule.useMins ?: 0, rule.restMins ?: 0)
        }

        KidsRuleType.Schedule -> {
            stringResource(
                R.string.kids_rule_schedule,
                daysLabel(DaysOfWeek(rule.days)),
                rule.start?.let { context.formatStoredTime(it) }.orEmpty(),
                rule.end?.let { context.formatStoredTime(it) }.orEmpty(),
            )
        }

        KidsRuleType.Now -> {
            stringResource(R.string.kids_rule_now, rule.durationMins ?: 0)
        }
    }
}

/** "1h 12m", or "48m" under an hour. */
@Composable
internal fun duration(mins: Int): String = LocalResources.current.usageDuration(mins)
