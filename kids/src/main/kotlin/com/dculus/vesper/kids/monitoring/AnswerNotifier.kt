package com.dculus.vesper.kids.monitoring

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dculus.vesper.kids.MainActivity
import com.dculus.vesper.kids.R
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** Tells the child what the parent answered to a request for more time. Never fails: the answer already applies. */
interface AnswerNotifier {
    fun approved(
        reqId: String,
        pkg: String,
        mins: Int,
    )

    fun denied(
        reqId: String,
        pkg: String,
    )
}

internal class AndroidAnswerNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val links: ParentLinkStore,
    ) : AnswerNotifier {
        override fun approved(
            reqId: String,
            pkg: String,
            mins: Int,
        ) = show(
            reqId,
            context.resources.getQuantityString(R.plurals.kids_answer_approved_title, mins, parent(), mins),
            context.getString(R.string.kids_answer_approved_text, label(pkg)),
        )

        override fun denied(
            reqId: String,
            pkg: String,
        ) = show(
            reqId,
            context.getString(R.string.kids_answer_denied_title, parent()),
            context.getString(R.string.kids_answer_denied_text, label(pkg)),
        )

        private fun parent() =
            links.parentName?.takeIf { it.isNotBlank() } ?: context.getString(R.string.kids_parent_fallback)

        private fun label(pkg: String): String =
            try {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (
                @Suppress("SwallowedException") e: PackageManager.NameNotFoundException,
            ) {
                pkg
            }

        @SuppressLint("MissingPermission") // areNotificationsEnabled() covers the runtime permission
        private fun show(
            reqId: String,
            title: String,
            text: String,
        ) {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.kids_answer_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
            val open =
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_monitoring)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build()
            // The request id is the tag, so a redelivered command replaces its notification.
            manager.notify(reqId, NOTIFICATION_ID, notification)
        }

        private companion object {
            const val CHANNEL_ID = "parent_answers"
            const val NOTIFICATION_ID = 4000
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnswerNotifierModule {
    @Binds
    abstract fun notifier(impl: AndroidAnswerNotifier): AnswerNotifier
}
