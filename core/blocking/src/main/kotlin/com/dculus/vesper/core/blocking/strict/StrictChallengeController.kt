package com.dculus.vesper.core.blocking.strict

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.model.EmergencyState
import com.dculus.vesper.core.model.Strictness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The challenge on screen. */
data class StrictChallengeState(
    val level: Strictness,
    val emergency: EmergencyState,
)

/**
 * Holds back one change until its challenge is met. A screen's ViewModel owns one (from [StrictGate.controller]) and
 * shows it with [StrictChallengeSheet].
 */
class StrictChallengeController internal constructor(
    private val gate: StrictGate,
    private val scope: CoroutineScope,
    private val analytics: Analytics,
) {
    private class Pending(
        val challenge: StrictChallenge,
        val check: suspend () -> StrictChallenge?,
        val action: suspend () -> Unit,
    )

    private val pending = MutableStateFlow<Pending?>(null)

    /** Null while nothing is being asked. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<StrictChallengeState?> =
        pending
            .flatMapLatest { p ->
                if (p == null) {
                    flowOf(null)
                } else {
                    gate.emergency(p.challenge.subject).map { StrictChallengeState(p.challenge.level, it) }
                }
            }.stateIn(scope, SharingStarted.WhileSubscribed(), null)

    /** Runs [action] now when [check] asks for nothing; otherwise keeps it until the challenge is met. */
    suspend fun guard(
        check: suspend () -> StrictChallenge?,
        action: suspend () -> Unit,
    ) {
        val challenge = check()
        if (challenge == null) {
            action()
        } else {
            pending.value = Pending(challenge, check, action)
        }
    }

    /** The countdown ran out or the sentence was typed. A locked block has nothing to pass. */
    fun pass() {
        val asked = pending.value ?: return
        if (asked.challenge.level == Strictness.LOCKED) return
        scope.launch {
            // It may have come into force while the person was waiting.
            val now = asked.check()
            if (now != null && now.level > asked.challenge.level) {
                pending.compareAndSet(asked, Pending(now, asked.check, asked.action))
            } else {
                finish(asked, "passed")
            }
        }
    }

    fun startEmergency() {
        val asked = pending.value ?: return
        scope.launch { gate.startEmergency(asked.challenge.subject) }
    }

    /** Makes the change once the emergency wait is over. */
    fun useEmergency() {
        val asked = pending.value ?: return
        scope.launch {
            if (gate.consumeEmergency(asked.challenge.subject)) finish(asked, "emergency")
        }
    }

    /** The person keeps things as they are. An emergency wait that was started goes on. */
    fun cancel() {
        pending.getAndUpdate { null }?.let { track(it, "abandoned") }
    }

    private suspend fun finish(
        asked: Pending,
        outcome: String,
    ) {
        if (!pending.compareAndSet(asked, null)) return
        track(asked, outcome)
        asked.action()
    }

    private fun track(
        asked: Pending,
        outcome: String,
    ) = analytics.track(
        AnalyticsEvents.STRICT_CHALLENGE,
        mapOf(
            AnalyticsEvents.Props.KIND to
                asked.challenge.level.name
                    .lowercase(),
            AnalyticsEvents.Props.OUTCOME to outcome,
        ),
    )
}
