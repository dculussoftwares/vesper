package com.dculus.vesper.feature.insights

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Whether the weekly notification can be shown, and how to get there. */
internal class NotificationAccess(
    val blocked: Boolean,
    /** The person just said no to the permission question. */
    val refused: Boolean,
    /** Asks for the permission when needed; the callback runs once the switch may go on. */
    val enable: () -> Unit,
    val openSettings: () -> Unit,
)

private fun Context.lacksNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

private fun Context.openNotificationSettings() {
    val intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null),
            )
        }
    startActivity(intent)
}

@Composable
internal fun rememberNotificationAccess(onEnable: () -> Unit): NotificationAccess {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var refused by rememberSaveable { mutableStateOf(false) }
    // Back from Settings: the answer may have changed.
    LifecycleResumeEffect(context) {
        enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refused = !granted
            enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (granted) onEnable()
        }
    return NotificationAccess(
        blocked = !enabled,
        refused = refused,
        enable = {
            if (context.lacksNotificationPermission()) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                onEnable()
            }
        },
        openSettings = { context.openNotificationSettings() },
    )
}
