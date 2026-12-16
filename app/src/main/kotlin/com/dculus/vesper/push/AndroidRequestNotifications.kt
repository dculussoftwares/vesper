package com.dculus.vesper.push

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.dculus.vesper.core.sync.AnsweredRequestNotifications
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

internal class AndroidRequestNotifications
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : AnsweredRequestNotifications {
        override fun cancel(reqId: String) =
            NotificationManagerCompat
                .from(context)
                .cancel(PushNotifier.requestTag(reqId), PushNotifier.notificationId(reqId))
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class RequestNotificationsModule {
    @Binds
    abstract fun notifications(impl: AndroidRequestNotifications): AnsweredRequestNotifications
}
