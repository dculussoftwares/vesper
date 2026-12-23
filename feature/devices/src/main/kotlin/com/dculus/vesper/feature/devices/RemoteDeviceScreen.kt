@file:Suppress("MagicNumber", "TooManyFunctions")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.TamperKind
import com.dculus.vesper.core.model.format12h
import com.dculus.vesper.core.model.formatMinutes
import com.dculus.vesper.core.model.mmss
import com.dculus.vesper.core.sync.KidsRule
import com.dculus.vesper.core.sync.KidsRuleType
import com.dculus.vesper.core.sync.RemoteBlock
import com.dculus.vesper.core.sync.clipDeviceName
import com.dculus.vesper.core.ui.charts.SmoothAreaChart
import com.dculus.vesper.core.ui.charts.dayAxisLabels
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.LocalTabBarPadding
import com.dculus.vesper.core.ui.components.Numeral
import com.dculus.vesper.core.ui.components.OnlinePill
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.components.StatusTag
import com.dculus.vesper.core.ui.components.StatusTagKind
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.V5TextField
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.components.daysLabel
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.fontScaledDp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime
import java.util.Locale

internal const val REMOTE_LIST_TAG = "remote_list"
internal const val REMOTE_HERO_TAG = "remote_hero"
internal const val REMOTE_LOCK_ALL_TAG = "remote_lock_all"
internal const val REMOTE_STATUS_TAG = "remote_status"
internal const val REMOTE_ALERT_TAG = "remote_alert"
internal const val REMOTE_REMIND_TAG = "remote_remind"
internal const val REMOTE_DISMISS_TAG = "remote_dismiss"
internal const val REMOTE_REQUEST_TAG = "remote_request"
internal const val REMOTE_FOCUS_STOP_TAG = "remote_focus_stop"
internal const val REMOTE_FOCUS_LEFT_TAG = "remote_focus_left"
internal const val REMOTE_NEW_BLOCK_TAG = "remote_new_block"
internal const val REMOTE_UNLINK_TAG = "remote_unlink"
internal const val REMOTE_RENAME_TAG = "remote_rename"
internal const val REMOTE_RENAME_FIELD_TAG = "remote_rename_field"
internal const val REMOTE_RENAME_SAVE_TAG = "remote_rename_save"
internal const val REMOTE_PILL_TAG = "remote_protection_pill"
internal const val REMOTE_ALL_APPS_TAG = "remote_all_apps"
internal const val REMOTE_BLOCKS_EMPTY_TAG = "remote_blocks_empty"
internal const val REMOTE_APPS_EMPTY_TAG = "remote_apps_empty"

/** How many of today's apps show before "See all apps"; locked ones always show. */
private const val TOP_APPS = 5

internal fun remoteFocusTag(mins: Int) = "remote_focus_$mins"

internal fun remoteBlockTag(id: String) = "remote_block_$id"

internal fun remoteLockTag(pkg: String) = "remote_lock_$pkg"

/** What the screen can ask for; the route wires these to the view model. */
internal data class RemoteActions(
    val onBack: () -> Unit = {},
    val onRemind: (List<RemoteAlertCard>) -> Unit = {},
    val onDismiss: (RemoteAlertCard) -> Unit = {},
    val onDismissProtection: (List<RemoteAlertCard>) -> Unit = {},
    val onShowProtection: () -> Unit = {},
    /** The unlock request buttons (M8-05): minutes to allow, or 0 for No. */
    val onDecide: (RemoteRequestCard, Int) -> Unit = { _, _ -> },
    val onStartFocus: (Int) -> Unit = {},
    val onStopFocus: () -> Unit = {},
    val onBlockEnabled: (blockId: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onNewBlock: () -> Unit = {},
    val onLockAll: () -> Unit = {},
    val onUnlockAll: () -> Unit = {},
    val onLock: (app: RemoteAppRow, locked: Boolean) -> Unit = { _, _ -> },
    val onUnlink: () -> Unit = {},
    val onRename: (String) -> Unit = {},
)

@Composable
internal fun RemoteDeviceRoute(
    onBack: () -> Unit,
    onNewBlock: (deviceId: String) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: RemoteDeviceViewModel,
    familyViewModel: FamilyLimitsViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val family by familyViewModel.state.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    val currentBack by rememberUpdatedState(onBack)
    val currentMessage by rememberUpdatedState(onMessage)
    // Leaving happens once, whichever comes first: the unlink result or the phone vanishing from the list.
    var left by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { event ->
            currentMessage(event.text(resources))
            if (event is RemoteEvent.Unlinked && !left) {
                left = true
                currentBack()
            }
        }
    }
    LaunchedEffect(familyViewModel) {
        familyViewModel.messages.collect { currentMessage(it.text(resources)) }
    }
    // The phone vanished while this screen was open (the child unlinked): there is nothing left to show.
    var wasReady by remember { mutableStateOf(false) }
    if (state is RemoteUiState.Ready) wasReady = true
    LaunchedEffect(state, wasReady) {
        if (state is RemoteUiState.NotFound && wasReady && !left) {
            left = true
            currentBack()
        }
    }
    val ready = state as? RemoteUiState.Ready
    val notificationsOff = notificationsBlocked()
    RemoteDeviceScreen(
        state = state,
        notificationsOff = notificationsOff,
        family = family,
        familyActions =
            FamilyActions(
                onDailyLimit = familyViewModel::setDailyLimit,
                onBedtime = familyViewModel::setBedtime,
                onGiveTime = familyViewModel::giveTime,
            ),
        now = { Instant.now() },
        actions =
            RemoteActions(
                onBack = onBack,
                onRemind = viewModel::remind,
                onDismiss = viewModel::dismiss,
                onDismissProtection = viewModel::dismissProtection,
                onShowProtection = viewModel::showProtection,
                onDecide = viewModel::decide,
                onStartFocus = viewModel::startFocus,
                onStopFocus = viewModel::stopFocus,
                onBlockEnabled = viewModel::setBlockEnabled,
                onNewBlock = { ready?.let { onNewBlock(it.device.id) } },
                onLockAll = viewModel::lockAll,
                onUnlockAll = viewModel::unlockAll,
                onLock = { app, locked -> viewModel.setLocked(app.label, app.pkg, locked) },
                onUnlink = viewModel::unlink,
                onRename = viewModel::rename,
            ),
    )
}

@Suppress("CyclomaticComplexMethod") // one line per event
private fun RemoteEvent.text(r: android.content.res.Resources): String =
    when (this) {
        is RemoteEvent.AppLocked -> r.getString(R.string.remote_toast_locked, app, device)
        is RemoteEvent.AppUnlocked -> r.getString(R.string.remote_toast_unlocked, app, device)
        is RemoteEvent.AllLocked -> r.getString(R.string.remote_toast_all_locked, device)
        RemoteEvent.AllUnlocked -> r.getString(R.string.remote_toast_all_unlocked)
        is RemoteEvent.FocusStarted -> r.getString(R.string.remote_toast_focus, device)
        is RemoteEvent.FocusStopped -> r.getString(R.string.remote_toast_focus_stopped)
        is RemoteEvent.Reminded -> r.getString(R.string.remote_toast_reminded, device)
        is RemoteEvent.RemindFailed -> r.getString(R.string.remote_toast_remind_failed, device)
        is RemoteEvent.Offline -> r.getString(R.string.remote_toast_offline, device)
        is RemoteEvent.Failed -> r.getString(R.string.remote_toast_failed, device)
        is RemoteEvent.Renamed -> r.getString(R.string.remote_toast_renamed, device)
        is RemoteEvent.RenameFailed -> r.getString(R.string.remote_toast_rename_failed, device)
        is RemoteEvent.RequestApproved -> r.getString(R.string.remote_toast_approved, device, minutesText(r, mins))
        RemoteEvent.RequestDenied -> r.getString(R.string.remote_toast_denied)
        is RemoteEvent.Unlinked -> r.getString(R.string.remote_toast_unlinked)
        is RemoteEvent.UnlinkFailed -> r.getString(R.string.remote_toast_unlink_failed, device)
    }

private fun FamilyEvent.text(r: android.content.res.Resources): String =
    when (this) {
        is FamilyEvent.DailySaved -> {
            r.getString(if (on) R.string.family_toast_daily_on else R.string.family_toast_daily_off, device)
        }

        is FamilyEvent.BedtimeSaved -> {
            r.getString(if (on) R.string.family_toast_bedtime_on else R.string.family_toast_bedtime_off, device)
        }

        is FamilyEvent.Gave -> {
            val on = app
            if (on == null) {
                r.getString(R.string.family_toast_gave, device, minutesText(r, mins))
            } else {
                r.getString(R.string.family_toast_gave_app, device, minutesText(r, mins), on)
            }
        }

        is FamilyEvent.Offline -> {
            r.getString(R.string.remote_toast_offline, device)
        }

        is FamilyEvent.BonusOffline -> {
            r.getString(R.string.family_toast_bonus_offline, device)
        }

        is FamilyEvent.Failed -> {
            r.getString(R.string.remote_toast_failed, device)
        }
    }

/** Prototype `fm`: "30 min", "1h", "1h 30m". */
private fun minutesText(
    r: android.content.res.Resources,
    mins: Int,
): String = if (mins < 60) r.getString(R.string.remote_minutes, mins) else formatMinutes(mins).replace(" 0m", "")

@Composable
internal fun RemoteDeviceScreen(
    state: RemoteUiState,
    now: () -> Instant,
    actions: RemoteActions,
    notificationsOff: Boolean = false,
    family: FamilyUiState? = null,
    familyActions: FamilyActions = FamilyActions(),
) = CompositionLocalProvider(LocalNow provides now) {
    V5Screen(darkContent = false) {
        RemoteDeviceList(state, now, actions, notificationsOff, family, familyActions)
    }
}

@Composable
private fun RemoteDeviceList(
    state: RemoteUiState,
    now: () -> Instant,
    actions: RemoteActions,
    notificationsOff: Boolean,
    family: FamilyUiState?,
    familyActions: FamilyActions,
) {
    val spacing = VesperTheme.spacing
    val ready = state as? RemoteUiState.Ready
    var allApps by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var familySheet by rememberSaveable { mutableStateOf<FamilySheet?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().testTag(REMOTE_LIST_TAG),
        contentPadding =
            PaddingValues(
                start = spacing.screenTabs,
                end = spacing.screenTabs,
                // The prototype's 56 dp top padding includes its 46 dp fake status bar.
                top = 10.dp,
                bottom = 40.dp + LocalTabBarPadding.current,
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap10),
    ) {
        item { Header(ready, actions.onBack) { renaming = true } }
        if (ready == null) {
            if (state is RemoteUiState.Loading) item { LoadingSpinner() }
            return@LazyColumn
        }
        if (ready.tucked.isNotEmpty() && ready.alerts.none { it.kind == TamperKind.PERMISSION_LOST }) {
            item { ProtectionPill(ready.tucked, actions.onShowProtection) }
        }
        item { Hero(ready) }
        if (notificationsOff) item { NotificationsOffCard() }
        attention(ready, actions)
        item {
            SectionHeader(
                stringResource(R.string.remote_controls_title),
                stringResource(R.string.remote_controls_sub, ready.device.name),
            )
        }
        item { LockCard(ready.device.allLocked, actions) }
        item { FocusCard(ready.device.focusEndsAt, now, actions) }
        if (family != null) familyItems(family) { familySheet = it }
        item { BlocksHeader(actions.onNewBlock) }
        if (ready.blocks.isEmpty()) {
            item(key = "blocks_empty") {
                EmptyCard(
                    stringResource(R.string.remote_blocks_empty_title),
                    stringResource(R.string.remote_blocks_empty_body),
                    REMOTE_BLOCKS_EMPTY_TAG,
                )
            }
        }
        items(ready.blocks, key = { "block_${it.rule.id}" }) { BlockRow(it, actions) }
        item {
            SectionHeader(
                stringResource(R.string.remote_apps_title),
                stringResource(R.string.remote_apps_sub, formatMinutes(ready.todayMins ?: 0)),
            )
        }
        if (ready.apps.isEmpty()) {
            item(key = "apps_empty") {
                EmptyCard(
                    stringResource(R.string.remote_apps_empty_title, ready.device.name),
                    stringResource(R.string.remote_apps_empty_body),
                    REMOTE_APPS_EMPTY_TAG,
                )
            }
        }
        val shown =
            if (allApps) ready.apps else ready.apps.filterIndexed { index, app -> index < TOP_APPS || app.locked }
        items(shown, key = { "app_${it.pkg}" }) { AppRow(it, actions) }
        if (allApps || shown.size < ready.apps.size) {
            item { AllAppsButton(allApps) { allApps = !allApps } }
        }
        item { RenameButton { renaming = true } }
        item { UnlinkButton(ready.unlinking, actions.onUnlink) }
    }
    if (family != null && ready != null) {
        FamilySheets(family, familySheet, familyActions) { familySheet = null }
    }
    if (renaming && ready != null) {
        RenameDialog(
            current = ready.device.name,
            onDismiss = { renaming = false },
            onSave = {
                renaming = false
                actions.onRename(it)
            },
        )
    }
}

@Composable
private fun Header(
    ready: RemoteUiState.Ready?,
    onBack: () -> Unit,
    onRename: () -> Unit,
) {
    val c = VesperTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(V5Icons.back, stringResource(R.string.link_back), onBack, Modifier.testTag(LINK_BACK_TAG))
        if (ready != null) {
            val device = ready.device
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = onRename)) {
                Text(
                    device.name,
                    style = VesperTheme.type.cardTitle.copy(fontSize = 22.sp),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle(ready)?.let {
                    Text(
                        it,
                        style = VesperTheme.type.body.copy(fontSize = 13.sp),
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(REMOTE_STATUS_TAG),
                    )
                }
            }
            OnlinePill(online = device.online)
        }
    }
}

/** "Pixel 7a · 74% battery"; an offline phone also says when it was last seen. */
@Composable
private fun subtitle(ready: RemoteUiState.Ready): String? {
    val device = ready.device
    val parts = mutableListOf<String>()
    if (device.model.isNotBlank()) parts += device.model
    device.battery?.let { parts += stringResource(R.string.remote_battery, it) }
    if (!device.online) lastSeenText(device.lastSeen)?.let { parts += it }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun clock(mins: Int) = String.format(Locale.ROOT, "%d:%02d", mins / 60, mins % 60)

private const val HOUR_CHART_MAX_MINS = 25

@Composable
private fun Hero(ready: RemoteUiState.Ready) {
    val white = VesperTheme.colors.onGradient
    val total = ready.todayMins ?: 0
    GlowCard(
        V5Gradients.brand,
        Modifier.fillMaxWidth().testTag(REMOTE_HERO_TAG),
        padding = 0.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.remote_hero_title), style = VesperTheme.type.label, color = white)
            Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                Numeral(clock(total), formatMinutes(total), fontSize = 72.sp, color = white)
            }
            val using = ready.device.currentApp?.takeIf { ready.device.online }
            if (using != null) {
                Text(
                    stringResource(R.string.remote_hero_using, using),
                    style = VesperTheme.type.label.copy(fontSize = 15.sp),
                    color = white,
                    textAlign = TextAlign.Center,
                )
            }
            ready.device.hourlyMins?.let {
                SmoothAreaChart(
                    values = it,
                    max = HOUR_CHART_MAX_MINS,
                    axisLabels = dayAxisLabels(),
                    contentDescription = stringResource(R.string.remote_dots_description),
                    modifier = Modifier.padding(horizontal = 6.dp),
                    highlightIndex =
                        LocalNow.current
                            .let { now -> remember { now().atZone(java.time.ZoneId.systemDefault()).hour } },
                )
            }
        }
    }
}

@Composable
internal fun agoText(mins: Long): String =
    when {
        mins < 1 -> stringResource(R.string.remote_ago_now)
        mins < 60 -> stringResource(R.string.remote_ago_min, mins)
        mins < 24 * 60 -> stringResource(R.string.remote_ago_hour, mins / 60)
        else -> stringResource(R.string.remote_ago_day, mins / (24 * 60))
    }

@Composable
internal fun RequestCard(
    request: RemoteRequestCard,
    deviceName: String,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    val options =
        listOf(
            stringResource(R.string.remote_request_15) to 15,
            stringResource(R.string.remote_request_30) to 30,
            stringResource(R.string.remote_request_60) to 60,
            stringResource(R.string.remote_request_no) to 0,
        )
    V5Card(Modifier.fillMaxWidth().testTag(REMOTE_REQUEST_TAG), radius = 30.dp, padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusTag(StatusTagKind.Request)
                Text(
                    agoText(request.agoMins),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                )
            }
            Text(
                stringResource(R.string.remote_request_body, deviceName, request.minutes, request.app),
                style = VesperTheme.type.body.copy(fontSize = 16.sp, lineHeight = 22.sp),
                color = c.ink,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { (label, mins) ->
                    CompactPill(
                        label,
                        onClick = { actions.onDecide(request, mins) },
                        modifier = Modifier.weight(1f),
                        dark = mins > 0,
                    )
                }
            }
        }
    }
}

@Composable
private fun LockCard(
    allLocked: Boolean,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    V5Card(
        Modifier.fillMaxWidth().testTag(REMOTE_LOCK_ALL_TAG),
        radius = 28.dp,
        containerColor = c.ink,
        padding = 16.dp,
        onClick = if (allLocked) actions.onUnlockAll else actions.onLockAll,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(V5Icons.lock, contentDescription = null, tint = c.onGradient, modifier = Modifier.size(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(if (allLocked) R.string.remote_unlock_title else R.string.remote_lock_title),
                    style = VesperTheme.type.cardTitle.copy(fontSize = 18.sp),
                    color = c.onGradient,
                )
                Text(
                    stringResource(if (allLocked) R.string.remote_unlock_sub else R.string.remote_lock_sub),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.onInkMuted,
                )
            }
        }
    }
}

private val FOCUS_MINS = listOf(25, 50, 90)

/** The three session lengths; while one runs, the countdown that stops it on tap. */
@Composable
private fun FocusCard(
    endsAt: Instant?,
    now: () -> Instant,
    actions: RemoteActions,
) {
    val leftMs = focusLeftMs(endsAt, now)
    if (leftMs > 0) {
        val white = VesperTheme.colors.onGradient
        GlowCard(
            V5Gradients.brand,
            Modifier.fillMaxWidth().testTag(REMOTE_FOCUS_STOP_TAG),
            radius = 28.dp,
            padding = 16.dp,
            onClick = actions.onStopFocus,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(V5Icons.timer, contentDescription = null, tint = white, modifier = Modifier.size(24.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.remote_focus_on),
                        style = VesperTheme.type.cardTitle.copy(fontSize = 18.sp),
                        color = white,
                    )
                    Text(
                        stringResource(R.string.remote_focus_left, mmss(leftMs)),
                        style = VesperTheme.type.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = white,
                        modifier = Modifier.testTag(REMOTE_FOCUS_LEFT_TAG),
                    )
                }
            }
        }
        return
    }
    V5Card(Modifier.fillMaxWidth(), radius = 28.dp, padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.remote_focus_start),
                style = VesperTheme.type.label,
                color = VesperTheme.colors.ink,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FOCUS_MINS.forEach { mins ->
                    CompactPill(
                        stringResource(R.string.remote_focus_option, mins),
                        onClick = { actions.onStartFocus(mins) },
                        dark = false,
                        modifier = Modifier.weight(1f).testTag(remoteFocusTag(mins)),
                    )
                }
            }
        }
    }
}

/** Milliseconds left of the focus session, re-read every second while one runs; 0 when none runs. */
@Composable
private fun focusLeftMs(
    endsAt: Instant?,
    now: () -> Instant,
): Long {
    val inspecting = LocalInspectionMode.current
    val clock by rememberUpdatedState(now)
    val current by produceState(clock(), endsAt) {
        value = clock()
        while (!inspecting && endsAt != null) {
            delay(1_000)
            value = clock()
        }
    }
    return endsAt?.let { it.toEpochMilli() - current.toEpochMilli() }?.coerceAtLeast(0) ?: 0L
}

@Composable
private fun EmptyCard(
    title: String,
    body: String,
    tag: String,
) {
    val c = VesperTheme.colors
    V5Card(Modifier.fillMaxWidth().testTag(tag), radius = 28.dp, padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = VesperTheme.type.label.copy(fontSize = 15.sp), color = c.ink)
            Text(body, style = VesperTheme.type.body.copy(fontSize = 13.sp), color = c.textSecondary)
        }
    }
}

@Composable
private fun BlocksHeader(onNewBlock: () -> Unit) {
    SectionHeader(stringResource(R.string.remote_blocks_title), stringResource(R.string.remote_blocks_sub)) {
        CompactPill(
            stringResource(R.string.remote_new_block),
            onClick = onNewBlock,
            modifier = Modifier.testTag(REMOTE_NEW_BLOCK_TAG),
            dark = true,
            height = 40.dp,
            icon = V5Icons.plus,
        )
    }
}

@Composable
private fun BlockRow(
    block: RemoteBlock,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    val name = block.rule.name
    V5Card(
        Modifier.fillMaxWidth().testTag(remoteBlockTag(block.rule.id)).alpha(if (block.enabled) 1f else 0.6f),
        radius = 28.dp,
        padding = 0.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The rule names no packages, so the tile shows the block's first letter.
            AppIconTile(block.rule.id, 34.dp, label = name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    name,
                    style = VesperTheme.type.label.copy(fontSize = 15.sp),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ruleSummary(block.rule),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                )
            }
            val label = stringResource(R.string.remote_block_toggle, name)
            V5Toggle(
                checked = block.enabled,
                onCheckedChange = { actions.onBlockEnabled(block.rule.id, it) },
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

@Composable
private fun ruleSummary(rule: KidsRule): String =
    when (rule.type) {
        KidsRuleType.Limit -> {
            stringResource(
                if (rule.hourly) R.string.remote_rule_limit_hourly else R.string.remote_rule_limit_daily,
                rule.limitMins ?: 0,
            )
        }

        KidsRuleType.Cycle -> {
            stringResource(R.string.remote_rule_cycle, rule.useMins ?: 0, rule.restMins ?: 0)
        }

        KidsRuleType.Schedule -> {
            stringResource(
                R.string.remote_rule_schedule,
                daysLabel(DaysOfWeek(rule.days)),
                rule.start?.to12h().orEmpty(),
                rule.end?.to12h().orEmpty(),
            )
        }

        KidsRuleType.Now -> {
            stringResource(R.string.remote_rule_now, rule.durationMins ?: 0)
        }
    }

@Composable
private fun AppRow(
    app: RemoteAppRow,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    V5Card(Modifier.fillMaxWidth().testTag("remote_app_${app.pkg}"), radius = 28.dp, padding = 0.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconTile(app.pkg, 38.dp, label = app.label)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        app.label,
                        style = VesperTheme.type.label.copy(fontSize = 15.sp),
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        formatMinutes(app.mins),
                        style = VesperTheme.type.body.copy(fontSize = 13.sp),
                        color = c.textSecondary,
                    )
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(c.track, RoundedCornerShape(2.dp))) {
                    Box(
                        Modifier
                            .fillMaxWidth(app.fraction)
                            .height(3.dp)
                            .background(if (app.locked) c.red else c.green, RoundedCornerShape(2.dp)),
                    )
                }
            }
            val label = stringResource(R.string.remote_lock_toggle, app.label)
            V5Toggle(
                checked = app.locked,
                onCheckedChange = { actions.onLock(app, it) },
                modifier = Modifier.testTag(remoteLockTag(app.pkg)).semantics { contentDescription = label },
            )
        }
    }
}

@Composable
private fun AllAppsButton(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    PillButton(
        stringResource(if (expanded) R.string.remote_apps_fewer else R.string.remote_apps_all),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(REMOTE_ALL_APPS_TAG),
        variant = PillButtonVariant.White,
        size = PillButtonSize.Compact,
    )
}

@Composable
private fun RenameButton(onClick: () -> Unit) {
    PillButton(
        stringResource(R.string.remote_rename),
        onClick = onClick,
        modifier = Modifier.padding(top = VesperTheme.spacing.gap6).testTag(REMOTE_RENAME_TAG),
        variant = PillButtonVariant.Text,
        size = PillButtonSize.Medium,
    )
}

/** Asks for a new name for the phone; Save stays off until the name is changed and not blank. */
@Composable
private fun RenameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val c = VesperTheme.colors
    var name by rememberSaveable { mutableStateOf(current) }
    val trimmed = name.trim()
    val shape = VesperTheme.shapes.cardLarge
    val spacing = VesperTheme.spacing
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .clip(shape)
                .background(c.surfaceRaised)
                .border(1.dp, c.hairline, shape)
                .padding(spacing.gap22),
            verticalArrangement = Arrangement.spacedBy(spacing.gap16),
        ) {
            Text(stringResource(R.string.remote_rename_title), style = VesperTheme.type.cardTitle, color = c.ink)
            V5TextField(
                value = name,
                onValueChange = { name = clipDeviceName(it) },
                placeholder = stringResource(R.string.remote_rename_placeholder),
                modifier = Modifier.testTag(REMOTE_RENAME_FIELD_TAG),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.gap8)) {
                PillButton(
                    text = stringResource(R.string.remote_rename_cancel),
                    onClick = onDismiss,
                    variant = PillButtonVariant.Secondary,
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = stringResource(R.string.remote_rename_save),
                    onClick = { onSave(trimmed) },
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f).testTag(REMOTE_RENAME_SAVE_TAG),
                    enabled = trimmed.isNotEmpty() && trimmed != current,
                )
            }
        }
    }
}

@Composable
private fun UnlinkButton(
    busy: Boolean,
    onClick: () -> Unit,
) {
    PillButton(
        stringResource(R.string.remote_unlink),
        onClick = onClick,
        modifier = Modifier.padding(top = 6.dp).testTag(REMOTE_UNLINK_TAG),
        variant = PillButtonVariant.Text,
        size = PillButtonSize.Medium,
        enabled = !busy,
        loading = busy,
        textColor = VesperTheme.colors.destructive,
    )
}

/** A pill with 14 dp side padding: the shared [PillButton] pads 24 dp, too much for four in a row. */
@Composable
internal fun CompactPill(
    text: String,
    onClick: () -> Unit,
    dark: Boolean,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 46.dp,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val c = VesperTheme.colors
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier
            .sizeIn(minHeight = VesperTheme.spacing.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .height(height)
                .clip(shape)
                .background(if (dark) c.ink else c.track)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = c.onGradient, modifier = Modifier.size(13.dp))
            }
            Text(
                text,
                style = VesperTheme.type.label,
                color = if (dark) c.onGradient else c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(widthDp = 360, heightDp = 780)
@Composable
internal fun RemoteDeviceEmptyPreview() {
    val device =
        LinkedDevice(
            id = "d1",
            name = "Aarav's phone",
            model = "Pixel 7a",
            battery = null,
            currentApp = null,
            online = false,
            lastSeen = null,
            alerts = emptyList(),
            requests = emptyList(),
            focusEndsAt = null,
        )
    RemoteDeviceScreen(
        RemoteUiState.Ready(device, emptyList(), emptyList(), emptyList(), emptyList(), todayMins = null),
        { Instant.EPOCH },
        RemoteActions(),
    )
}

/** A stored "HH:mm" bound as "h:mm AM/PM"; text that is not a valid time is shown as is. */
private fun String.to12h(): String = runCatching { LocalTime.parse(this).format12h() }.getOrDefault(this)
