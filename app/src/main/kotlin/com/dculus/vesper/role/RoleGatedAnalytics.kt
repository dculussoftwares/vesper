package com.dculus.vesper.role

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/**
 * Anonymous stats are for a parent's own phone. While this is a child's phone nothing is tracked, no answer is asked
 * for or recorded, and the consent reads "declined" (Play Families policy: a child's phone sends no analytics, ever).
 * Back on a parent's phone the saved answer applies again.
 */
class RoleGatedAnalytics(
    private val analytics: Analytics,
    private val controller: AnalyticsConsentController,
    private val roles: RoleStore,
) : Analytics,
    AnalyticsConsentController {
    override fun track(
        event: String,
        properties: Map<String, Any?>,
    ) {
        if (!roles.isChild) analytics.track(event, properties)
    }

    override val consent: Flow<AnalyticsConsent> =
        roles.role.map { it == AppRole.CHILD }.distinctUntilChanged().transformLatest { child ->
            if (child) emitAll(flowOf(AnalyticsConsent.DECLINED)) else emitAll(controller.consent)
        }

    override suspend fun grant() {
        if (!roles.isChild) controller.grant()
    }

    override suspend fun decline() {
        if (!roles.isChild) controller.decline()
    }
}
