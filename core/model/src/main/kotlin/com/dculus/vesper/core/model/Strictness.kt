package com.dculus.vesper.core.model

/**
 * How hard the person made it to loosen a block or end a break on this phone. Ordered from least to most strict.
 * A challenge is named by the same values: [OFF] means "no challenge".
 */
enum class Strictness {
    /** One tap, as before. */
    OFF,

    /** A countdown that has to stay on screen. */
    WAIT,

    /** Type a short sentence. */
    TYPE,

    /** Cannot be loosened while it is in force; [WAIT] otherwise. */
    LOCKED,
}

/** An emergency unlock that was started for [subject]; times are since boot, so the wall clock cannot shorten it. */
data class EmergencyRequest(
    val subject: String,
    val startedElapsedMs: Long,
    val bootCount: Int,
)

/** Where the emergency unlock of one subject stands. */
sealed interface EmergencyState {
    data object None : EmergencyState

    data class Waiting(
        val remainingMs: Long,
    ) : EmergencyState

    /** The wait is over: that one change is allowed until the window closes. */
    data object Ready : EmergencyState
}

const val EMERGENCY_WAIT_MS = 5 * 60_000L

/** How long after the wait the change stays allowed. */
const val EMERGENCY_WINDOW_MS = 5 * 60_000L

/** [nowElapsedMs] and [bootCount] are those of now. A reboot resets the time since boot, so it cancels the wait. */
fun emergencyState(
    request: EmergencyRequest?,
    subject: String,
    nowElapsedMs: Long,
    bootCount: Int,
): EmergencyState {
    if (request == null || request.subject != subject || request.bootCount != bootCount) return EmergencyState.None
    val waited = nowElapsedMs - request.startedElapsedMs
    return when {
        waited < 0 -> EmergencyState.None
        waited < EMERGENCY_WAIT_MS -> EmergencyState.Waiting(EMERGENCY_WAIT_MS - waited)
        waited < EMERGENCY_WAIT_MS + EMERGENCY_WINDOW_MS -> EmergencyState.Ready
        else -> EmergencyState.None
    }
}
