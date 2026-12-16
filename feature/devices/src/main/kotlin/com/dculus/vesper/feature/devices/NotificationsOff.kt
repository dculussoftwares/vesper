package com.dculus.vesper.feature.devices

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.theme.VesperTheme
import timber.log.Timber

internal const val NOTIFICATIONS_OFF_TAG = "notifications_off"

/** The parent app's push channels (`PushNotifier` in `:app`). */
private val PUSH_CHANNELS = listOf("requests", "protection")

private fun Context.pushesBlocked(): Boolean {
    val manager = NotificationManagerCompat.from(this)
    return !manager.areNotificationsEnabled() ||
        PUSH_CHANNELS.any { manager.getNotificationChannel(it)?.importance == NotificationManager.IMPORTANCE_NONE }
}

/** Whether a push from a child's phone would be dropped; read again on every return to the screen. */
@Composable
internal fun notificationsBlocked(): Boolean {
    val context = LocalContext.current
    var blocked by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        blocked = context.pushesBlocked()
        onPauseOrDispose {}
    }
    return blocked
}

@Composable
internal fun NotificationsOffCard() {
    val c = VesperTheme.colors
    val context = LocalContext.current
    V5Card(Modifier.fillMaxWidth().testTag(NOTIFICATIONS_OFF_TAG), radius = 30.dp, padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.notifications_off_title), style = VesperTheme.type.label, color = c.ink)
            Text(
                stringResource(R.string.notifications_off_body),
                style = VesperTheme.type.body.copy(fontSize = 13.sp),
                color = c.textSecondary,
            )
            PillButton(
                stringResource(R.string.notifications_off_action),
                onClick = { context.openNotificationSettings() },
                modifier = Modifier.fillMaxWidth(),
                size = PillButtonSize.Compact,
            )
        }
    }
}

private fun Context.openNotificationSettings() {
    try {
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
        )
    } catch (
        @Suppress("SwallowedException") e: ActivityNotFoundException,
    ) {
        Timber.w("No notification settings screen")
    }
}
