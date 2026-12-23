package com.dculus.vesper.push

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dculus.vesper.R
import com.dculus.vesper.core.ui.text.shortDuration
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shows the pushes as notifications, only when the notification permission is granted. A request carries buttons to
 * approve 15, 30 or 60 minutes, or to deny: [RequestActionReceiver] answers without opening the app.
 */
@Singleton
internal class PushNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        @SuppressLint("MissingPermission") // checked in canNotify()
        fun show(message: PushMessage) {
            if (!canNotify()) return
            ensureChannels()
            // Requests and protection news have their own channel, so silencing one keeps the other.
            val channel = if (message is PushMessage.Request) CHANNEL_ID else PROTECTION_CHANNEL_ID
            val builder =
                NotificationCompat
                    .Builder(context, channel)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setAutoCancel(true)
            val id = notificationId(message.key)
            var tag: String? = null
            when (message) {
                is PushMessage.Request -> {
                    tag = requestTag(message.reqId)
                    builder.askFor(message, id)
                }

                is PushMessage.Unlinked -> {
                    builder.news(
                        context.getString(R.string.push_unlinked_title, message.device),
                        R.string.push_unlinked_text,
                    )
                }

                is PushMessage.PermissionLost -> {
                    builder
                        .news(
                            context.getString(alertTitle(message.permission), message.device),
                            R.string.push_alert_text,
                        )
                        // A duplicate delivery of the same alert updates its notification without sounding again.
                        .setOnlyAlertOnce(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                }

                is PushMessage.Restored -> {
                    builder.news(
                        context.getString(restoredTitle(message.permission), message.device),
                        R.string.push_restored_text,
                    )
                }

                is PushMessage.Offline -> {
                    builder.news(
                        context.getString(R.string.push_offline_title, message.device),
                        R.string.push_offline_text,
                    )
                }
            }
            // An unlinked phone has no screen to open.
            builder.setContentIntent(openApp(id, message.deviceId.takeIf { message !is PushMessage.Unlinked }))
            NotificationManagerCompat.from(context).notify(tag, id, builder.build())
        }

        private fun NotificationCompat.Builder.news(
            title: String,
            text: Int,
        ): NotificationCompat.Builder =
            setContentTitle(title)
                .setContentText(context.getString(text))
                .setCategory(NotificationCompat.CATEGORY_STATUS)

        private fun NotificationCompat.Builder.askFor(
            message: PushMessage.Request,
            id: Int,
        ) {
            setContentTitle(context.getString(R.string.push_request_title, message.device))
                .setContentText(
                    context.resources.getQuantityString(
                        R.plurals.push_request_text,
                        message.minutes,
                        message.minutes,
                        message.app,
                    ),
                ).setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
            NOTIFICATION_APPROVALS.forEach { mins ->
                addAction(
                    0,
                    context.getString(R.string.push_request_approve, context.resources.shortDuration(mins)),
                    answer(id, RequestAnswer(message.deviceId, message.reqId, mins)),
                )
            }
            // Android shows three buttons; where a fourth fits it is "No". Everywhere else "No" is on the
            // Remote screen's amber card, one tap from the notification itself.
            addAction(
                0,
                context.getString(R.string.push_request_deny),
                answer(id, RequestAnswer(message.deviceId, message.reqId, 0)),
            )
        }

        /** What one notification stands for. "Back on" shares its warning's key, so it replaces "turned off". */
        private val PushMessage.key: String
            get() =
                when (this) {
                    is PushMessage.Request -> reqId
                    is PushMessage.Unlinked -> "unlinked-$deviceId"
                    is PushMessage.PermissionLost -> "alert-$alertId"
                    is PushMessage.Restored -> "alert-$alertId"
                    is PushMessage.Offline -> "offline-$deviceId"
                }

        private fun answer(
            notificationId: Int,
            answer: RequestAnswer,
        ): PendingIntent {
            val intent =
                Intent(context, RequestActionReceiver::class.java)
                    .setAction(RequestActionReceiver.ACTION_ANSWER)
                    .putExtra(RequestActionReceiver.EXTRA_DEVICE_ID, answer.deviceId)
                    .putExtra(RequestActionReceiver.EXTRA_REQ_ID, answer.reqId)
                    .putExtra(RequestActionReceiver.EXTRA_MINUTES, answer.minutes)
            // One PendingIntent per request and answer: the extras differ, so the system must not merge them.
            return PendingIntent.getBroadcast(
                context,
                notificationId * REQUEST_CODE_FACTOR + answer.minutes,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        /** Opens the app on [deviceId]'s screen. The request code keeps one phone's intent from replacing another's. */
        private fun openApp(
            requestCode: Int,
            deviceId: String?,
        ): PendingIntent? =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                if (deviceId != null) it.putExtra(EXTRA_OPEN_DEVICE, deviceId)
                PendingIntent.getActivity(
                    context,
                    requestCode,
                    it,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }

        private fun canNotify(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        private fun ensureChannels() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            listOf(
                CHANNEL_ID to R.string.push_channel_name,
                PROTECTION_CHANNEL_ID to R.string.push_protection_channel_name,
            ).forEach { (id, name) ->
                manager.createNotificationChannel(
                    NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_HIGH),
                )
            }
        }

        companion object {
            const val CHANNEL_ID = "requests"
            const val PROTECTION_CHANNEL_ID = "protection"

            /** String extra of the launch intent: the linked phone whose screen to open. */
            const val EXTRA_OPEN_DEVICE = "com.dculus.vesper.extra.OPEN_DEVICE"

            internal fun requestTag(reqId: String) = "request-$reqId"

            /** Takes a request's notification down, including one posted by a version that did not tag it. */
            internal fun cancelRequest(
                context: Context,
                reqId: String,
            ) {
                val manager = NotificationManagerCompat.from(context)
                manager.cancel(requestTag(reqId), notificationId(reqId))
                manager.cancel(notificationId(reqId))
            }

            private const val REQUEST_CODE_FACTOR = 1000

            /** A stable positive id per request, so the same request replaces itself and can be cancelled. */
            internal fun notificationId(key: String): Int = (key.hashCode() and Int.MAX_VALUE) % ID_RANGE + ID_BASE

            private const val ID_BASE = 2000
            private const val ID_RANGE = 1_000_000
        }
    }

/** "Accessibility turned off on {name}" and its siblings. */
internal fun alertTitle(permission: String): Int =
    when (permission) {
        "accessibility" -> R.string.push_alert_accessibility
        "usage" -> R.string.push_alert_usage
        "overlay" -> R.string.push_alert_overlay
        "notifications" -> R.string.push_alert_notifications
        else -> R.string.push_alert_other
    }

/** "{name}: Accessibility is back on" and its siblings. */
internal fun restoredTitle(permission: String): Int =
    when (permission) {
        "accessibility" -> R.string.push_restored_accessibility
        "usage" -> R.string.push_restored_usage
        "overlay" -> R.string.push_restored_overlay
        "notifications" -> R.string.push_restored_notifications
        else -> R.string.push_restored_other
    }
