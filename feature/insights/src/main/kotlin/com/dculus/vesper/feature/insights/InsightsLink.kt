package com.dculus.vesper.feature.insights

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Boolean extra on the launch intent: the weekly notification was tapped, open Insights on the Week range. */
const val EXTRA_OPEN_INSIGHTS = "com.dculus.vesper.extra.OPEN_INSIGHTS"

/** What the app shell asks of the Insights screen, which may not exist yet when it asks. */
@Singleton
class InsightsRequests
    @Inject
    constructor() {
        private val requested = MutableStateFlow(false)

        /** True until the screen has switched to the current week. */
        val week: StateFlow<Boolean> = requested.asStateFlow()

        fun openWeek() {
            requested.value = true
        }

        internal fun consumed() {
            requested.value = false
        }
    }
