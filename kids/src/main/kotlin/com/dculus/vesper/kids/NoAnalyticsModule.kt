package com.dculus.vesper.kids

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import com.dculus.vesper.core.analytics.NoAnalytics
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Vesper Kids runs on a child's phone and sends no analytics, ever (Play Families policy). The shared onboarding code
 * asks for [Analytics]; here it gets [NoAnalytics], which drops everything. The OpenPanel client lives only in `:app`.
 */
@Module
@InstallIn(SingletonComponent::class)
object NoAnalyticsModule {
    @Provides
    fun analytics(): Analytics = NoAnalytics

    @Provides
    fun consent(): AnalyticsConsentController = NoAnalytics
}
