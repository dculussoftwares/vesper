@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.TamperKind
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.LocalTabBarPadding
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.text.usageDuration
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.time.Instant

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
                stringResource(R.string.remote_apps_sub, LocalResources.current.usageDuration(ready.todayMins ?: 0)),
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
