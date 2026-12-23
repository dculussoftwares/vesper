@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.model.formatMinutes
import java.time.Instant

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
