package com.dculus.vesper.feature.insights

/** User actions on the Insights screen. */
internal sealed interface InsightsEvent {
    data class SelectRange(
        val range: InsightsRange,
    ) : InsightsEvent

    data object PreviousDay : InsightsEvent

    data object NextDay : InsightsEvent

    data object PreviousWeek : InsightsEvent

    data object NextWeek : InsightsEvent

    data class SetWeeklyNotification(
        val on: Boolean,
    ) : InsightsEvent

    data object OpenNotificationSettings : InsightsEvent

    data class SelectMetric(
        val metric: InsightsMetric,
    ) : InsightsEvent
}
