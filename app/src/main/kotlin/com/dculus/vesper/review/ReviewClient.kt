package com.dculus.vesper.review

import android.app.Activity
import android.content.Context
import com.dculus.vesper.core.update.isInstalledFromPlay
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import javax.inject.Inject

/** Google Play's in-app review flow. */
internal interface ReviewClient {
    /** Gets a flow ready to show. Throws when Play cannot offer one. */
    suspend fun request(): ReviewFlow
}

internal fun interface ReviewFlow {
    /** Returns when Play is done. It never says whether the card was shown or a review given. */
    suspend fun launch(activity: Activity)
}

/** What Android knows about how this app was installed. */
internal interface InstallInfo {
    fun firstInstalledAt(): Instant

    fun fromPlay(): Boolean
}

internal class PlayReviewClient
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ReviewClient {
        override suspend fun request(): ReviewFlow {
            val manager = ReviewManagerFactory.create(context)
            val info = manager.requestReview()
            return ReviewFlow { activity -> manager.launchReview(activity, info) }
        }
    }

internal class AndroidInstallInfo
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : InstallInfo {
        override fun firstInstalledAt(): Instant =
            Instant.ofEpochMilli(context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime)

        override fun fromPlay(): Boolean = context.isInstalledFromPlay()
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ReviewModule {
    @Binds
    abstract fun client(impl: PlayReviewClient): ReviewClient

    @Binds
    abstract fun installInfo(impl: AndroidInstallInfo): InstallInfo
}
