@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.TamperKind
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.components.StatusTag
import com.dculus.vesper.core.ui.components.StatusTagKind
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.text.shortDuration
import com.dculus.vesper.core.ui.theme.VesperTheme

/** What waits for the parent, most urgent first: lost protection, the child's requests, then plain notes. */
internal fun LazyListScope.attention(
    ready: RemoteUiState.Ready,
    actions: RemoteActions,
) {
    val (protection, notes) = ready.alerts.partition { it.kind == TamperKind.PERMISSION_LOST }
    if (protection.isEmpty() && notes.isEmpty() && ready.requests.isEmpty()) return
    item {
        SectionHeader(
            stringResource(R.string.remote_attention_title),
            stringResource(R.string.remote_attention_sub),
        )
    }
    if (protection.isNotEmpty()) {
        item(key = "protection") { ProtectionCard(protection, ready.reminded, actions) }
    }
    items(ready.requests, key = { "request_${it.id}" }) { RequestCard(it, ready.device.name, actions) }
    items(notes, key = { "alert_${it.id}" }) { NoteRow(it, actions.onDismiss) }
}

@StringRes
private fun permissionLabel(permission: String): Int =
    when (permission.lowercase()) {
        "accessibility" -> R.string.remote_permission_accessibility
        "usage" -> R.string.remote_permission_usage
        "overlay" -> R.string.remote_permission_overlay
        "notifications" -> R.string.remote_permission_notifications
        else -> R.string.remote_permission_other
    }

/** One card for every lost permission of the phone, with one reminder and one dismiss. */
@Composable
private fun ProtectionCard(
    alerts: List<RemoteAlertCard>,
    reminded: Set<String>,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    val permissions = alerts.map { it.permissionName }.distinct()
    val sent = alerts.all { it.id in reminded }
    V5Card(Modifier.fillMaxWidth().testTag(REMOTE_ALERT_TAG), radius = 30.dp, padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusTag(StatusTagKind.ProtectionOff)
                Text(
                    agoText(alerts.minOf { it.agoMins }),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                )
            }
            Text(
                pluralStringResource(R.plurals.remote_protection_body, permissions.size),
                style = VesperTheme.type.body.copy(fontSize = 16.sp, lineHeight = 22.sp),
                color = c.ink,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                permissions.forEach { permission ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c.red))
                        Text(stringResource(permissionLabel(permission)), style = VesperTheme.type.label, color = c.ink)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    stringResource(if (sent) R.string.remote_alert_reminded else R.string.remote_alert_remind),
                    onClick = { actions.onRemind(alerts) },
                    // The longer label needs the room: equal halves cut it to "Send remind…".
                    modifier = Modifier.weight(1.6f).testTag(REMOTE_REMIND_TAG),
                    size = PillButtonSize.Compact,
                    enabled = !sent,
                )
                PillButton(
                    stringResource(R.string.remote_alert_dismiss),
                    onClick = { actions.onDismissProtection(alerts) },
                    modifier = Modifier.weight(1f).testTag(REMOTE_DISMISS_TAG),
                    variant = PillButtonVariant.Secondary,
                    size = PillButtonSize.Compact,
                )
            }
        }
    }
}

/** An alert there is nothing to do about: one line and a way to clear it. */
@Composable
private fun NoteRow(
    alert: RemoteAlertCard,
    onDismiss: (RemoteAlertCard) -> Unit,
) {
    val c = VesperTheme.colors
    val body =
        stringResource(
            if (alert.kind == TamperKind.UNLINKED) R.string.devices_alert_unlinked else R.string.devices_alert_offline,
        )
    val dismiss = stringResource(R.string.remote_alert_dismiss)
    V5Card(Modifier.fillMaxWidth().testTag(REMOTE_ALERT_TAG), radius = 28.dp, padding = 0.dp) {
        Row(Modifier.padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(body, style = VesperTheme.type.label, color = c.ink)
                Text(
                    agoText(alert.agoMins),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                )
            }
            Box(
                Modifier
                    .sizeIn(VesperTheme.spacing.minTouchTarget, VesperTheme.spacing.minTouchTarget)
                    .clickable(onClickLabel = dismiss, role = Role.Button) { onDismiss(alert) }
                    .testTag(REMOTE_DISMISS_TAG),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    V5Icons.close,
                    contentDescription = dismiss,
                    tint = c.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** Under the header after "Dismiss": protection may still be off, and this brings the card back. */
@Composable
internal fun ProtectionPill(
    alerts: List<RemoteAlertCard>,
    onClick: () -> Unit,
) {
    val c = VesperTheme.colors
    val count = alerts.map { it.permissionName }.distinct().size
    Box(
        Modifier
            .sizeIn(minHeight = VesperTheme.spacing.minTouchTarget)
            .testTag(REMOTE_PILL_TAG)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            pluralStringResource(R.plurals.remote_protection_pill, count, count),
            style = VesperTheme.type.label.copy(fontSize = 13.sp),
            color = c.onGradient,
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(c.red)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
        )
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
    val res = LocalResources.current
    val options =
        listOf(
            res.shortDuration(15) to 15,
            res.shortDuration(30) to 30,
            res.shortDuration(60) to 60,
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
                pluralStringResource(
                    R.plurals.remote_request_body,
                    request.minutes,
                    deviceName,
                    request.minutes,
                    request.app,
                ),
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
