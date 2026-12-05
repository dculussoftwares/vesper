package com.dculus.vesper.core.blocking.standard

import android.app.Notification
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat

/**
 * Runs [start] (a `startForeground` call) and reports whether Android allowed it. Android 12+ refuses to promote a
 * service from the background (`ForegroundServiceStartNotAllowedException`, an [IllegalStateException]), even when
 * the service itself was started; left uncaught it kills the whole process. A missing foreground-service permission
 * or type is a [SecurityException]. Both are logged through [log] and answered with `false`; the caller then calls
 * `stopSelf()` and returns `START_NOT_STICKY`, and the next app open or the watchdog tries again.
 */
fun guardedStartForeground(
    log: (String) -> Unit,
    start: () -> Unit,
): Boolean =
    try {
        start()
        true
    } catch (e: IllegalStateException) {
        log("startForeground refused: ${e.javaClass.simpleName}: ${e.message}")
        false
    } catch (e: SecurityException) {
        log("startForeground not permitted: ${e.message}")
        false
    }

/** `startForeground` with the `specialUse` type on Android 14+, guarded by [guardedStartForeground]. */
fun Service.promoteToForeground(
    id: Int,
    notification: Notification,
    log: (String) -> Unit,
): Boolean =
    guardedStartForeground(log) {
        ServiceCompat.startForeground(
            this,
            id,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
    }
