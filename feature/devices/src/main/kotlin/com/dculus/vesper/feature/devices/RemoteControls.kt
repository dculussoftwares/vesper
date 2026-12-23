@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.mmss
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.VesperTheme
import kotlinx.coroutines.delay
import java.time.Instant

@Composable
internal fun LockCard(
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
internal fun FocusCard(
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
