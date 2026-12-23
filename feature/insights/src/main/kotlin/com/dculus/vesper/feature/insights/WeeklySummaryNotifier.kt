package com.dculus.vesper.feature.insights

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dculus.vesper.core.ui.text.usageDuration
import com.dculus.vesper.core.usage.WeekComparison
import com.dculus.vesper.core.usage.WeeklyReport
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal interface WeeklySummaryNotifier {
    /** Posts the week's comparison. False when there is nothing to compare or notifications are off. */
    fun notify(report: WeeklyReport): Boolean
}

internal class AndroidWeeklySummaryNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : WeeklySummaryNotifier {
        override fun notify(report: WeeklyReport): Boolean {
            val comparison = report.comparison
            val manager = NotificationManagerCompat.from(context)
            val canPost = comparison != null && manager.areNotificationsEnabled()
            if (canPost) post(manager, checkNotNull(comparison), report)
            return canPost
        }

        @SuppressLint("MissingPermission") // areNotificationsEnabled() is false without POST_NOTIFICATIONS
        private fun post(
            manager: NotificationManagerCompat,
            comparison: WeekComparison,
            report: WeeklyReport,
        ) {
            ensureChannel()
            val title =
                when (comparison) {
                    is WeekComparison.Less -> {
                        context.getString(
                            R.string.insights_notification_less,
                            context.resources.usageDuration(comparison.mins),
                        )
                    }

                    is WeekComparison.More -> {
                        context.getString(
                            R.string.insights_notification_more,
                            context.resources.usageDuration(comparison.mins),
                        )
                    }

                    WeekComparison.Same -> {
                        context.getString(R.string.insights_notification_same)
                    }
                }
            val text =
                context.getString(
                    R.string.insights_week_averages,
                    context.resources.usageDuration(checkNotNull(report.avgMins)),
                    context.resources.usageDuration(checkNotNull(report.previousAvgMins)),
                )
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_weekly_summary)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setAutoCancel(true)
                    .setContentIntent(openInsights())
                    .build()
            manager.notify(NOTIFICATION_ID, notification)
        }

        private fun openInsights(): PendingIntent? =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(
                    context,
                    NOTIFICATION_ID, // its own request code: extras alone don't tell PendingIntents apart
                    it.putExtra(EXTRA_OPEN_INSIGHTS, true),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }

        private fun ensureChannel() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.insights_weekly_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        companion object {
            const val CHANNEL_ID = "weekly_summary"
            const val NOTIFICATION_ID = 4001
        }
    }
