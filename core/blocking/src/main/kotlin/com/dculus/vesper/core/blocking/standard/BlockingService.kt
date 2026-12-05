package com.dculus.vesper.core.blocking.standard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.R
import com.dculus.vesper.core.blocking.engine.AccessibilityStaleMonitor
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service of the standard engine (blocking without Accessibility). The phone app keeps it up whenever the
 * engine could run (Usage access + Display over other apps), even while Accessibility works: it then only keeps the
 * process alive, so the system cannot freeze it overnight, and is the hot standby that takes over when Accessibility
 * dies or freezes. The [UsageEventsForegroundSource] polls only while the mode is [EngineMode.STANDARD], so time is
 * never booked twice. It stops when the engine becomes impossible (a permission was revoked). Declared in the phone
 * app's manifest only (`specialUse`). The notification says which source is blocking.
 */
@AndroidEntryPoint
class BlockingService : Service() {
    @Inject internal lateinit var arbiter: EngineModeArbiter

    @Inject internal lateinit var session: StandardEngineSession

    @Inject internal lateinit var staleMonitor: AccessibilityStaleMonitor

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running = false
    private var owner = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        BlockingLog.init(applicationContext)
        ensureChannel(this)
        // Always promote first: a service started with startForegroundService must call startForeground in time.
        // Android 12+ may refuse that from the background; stop quietly instead of crashing the process.
        val promoted =
            promoteToForeground(NOTIFICATION_ID, buildNotification(this, arbiter.mode.value)) {
                BlockingLog.log("Service", it)
            }
        val mode = if (promoted) arbiter.refresh() else arbiter.mode.value
        val standby = arbiter.standbyPossible.value
        BlockingLog.log("Service", "start command: promoted=$promoted mode $mode standby=$standby running=$running")
        if (!promoted || !standby) {
            if (promoted) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            owner = session.claim()
            scope.launch {
                arbiter.mode.collect { mode ->
                    follow(mode)
                    notifyMode(mode)
                }
            }
            scope.launch { arbiter.standbyPossible.collect { if (!it) stopSelf() } }
            scope.launch(Dispatchers.Default) { staleMonitor.run() }
        }
        return START_STICKY
    }

    /** The usage poller runs only while it is the source; otherwise this service just keeps the process alive. */
    private fun follow(mode: EngineMode) {
        if (mode == EngineMode.STANDARD) session.start(owner) else session.stop(owner)
    }

    private fun notifyMode(mode: EngineMode) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(this, mode))
    }

    override fun onDestroy() {
        BlockingLog.log("Service", "destroyed")
        if (running) {
            running = false
            session.stop(owner)
        }
        scope.cancel()
        arbiter.refresh()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "blocking_engine"
        const val NOTIFICATION_ID = 1002

        internal fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.blocking_service_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                )
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** The words under the title: which source is blocking right now, or that the service is standing by. */
        @StringRes
        internal fun textFor(mode: EngineMode): Int =
            when (mode) {
                EngineMode.ACCESSIBILITY -> R.string.blocking_service_text_accessibility
                EngineMode.STANDARD -> R.string.blocking_service_text_standard
                EngineMode.OFF -> R.string.blocking_service_text_standby
            }

        internal fun buildNotification(
            context: Context,
            mode: EngineMode,
        ): Notification {
            val open =
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                    PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
                }
            return NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_blocking_service)
                .setContentTitle(context.getString(R.string.blocking_service_title))
                .setContentText(context.getString(textFor(mode)))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(open)
                .build()
        }
    }
}
