package com.dculus.vesper.core.blocking.strict

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.blocking.engine.AppUsageProvider
import com.dculus.vesper.core.blocking.engine.BootCounter
import com.dculus.vesper.core.blocking.engine.CycleStateStore
import com.dculus.vesper.core.blocking.engine.MonotonicClock
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.EmergencyUnlockRepository
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.EmergencyRequest
import com.dculus.vesper.core.model.EmergencyState
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.emergencyState
import com.dculus.vesper.core.model.requiredChallenge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import java.time.Clock
import java.time.ZonedDateTime
import javax.inject.Inject

/** What has to be done before one change. [subject] names what is changed, for the emergency unlock. */
data class StrictChallenge(
    val subject: String,
    /** Never [Strictness.OFF]. */
    val level: Strictness,
)

/**
 * The one place that decides whether loosening something on this phone needs a challenge first. Every screen that can
 * switch off, delete or loosen asks here, through a [StrictChallengeController]. Null means go ahead.
 */
@Suppress("LongParameterList") // one collaborator per fact it needs
class StrictGate
    @Inject
    constructor(
        private val usage: AppUsageProvider,
        private val cycles: CycleStateStore,
        private val breaks: BreakRepository,
        private val emergencies: EmergencyUnlockRepository,
        private val clock: Clock,
        private val monotonic: MonotonicClock,
        private val boots: BootCounter,
        private val analytics: Analytics,
    ) {
        private val state = BlockState(usage, cycles)

        /** Before [old] becomes [new] (null = deleted). A child's block is the parent's business: never asks. */
        suspend fun forBlock(
            old: Block,
            new: Block?,
        ): StrictChallenge? {
            if (old.target != BlockTarget.ThisPhone || old.strictness == Strictness.OFF || old == new) return null
            val now = ZonedDateTime.ofInstant(clock.instant(), clock.zone)
            val level =
                requiredChallenge(
                    old,
                    new,
                    now.toInstant(),
                    inForce = state.isInForce(old, now),
                    losesProgress = new != null && state.losesProgress(old, new, now),
                )
            return challenge("block:${old.id}", level)
        }

        /** Before the running break is ended early. */
        suspend fun forEndingBreak(): StrictChallenge? {
            val session = runningBreak() ?: return null
            return challenge("break:${session.startedAt.toEpochMilli()}", session.strictness)
        }

        /** Before [pkg] is added to the always allowed apps, which would open it during a running break. */
        suspend fun forAllowingApp(pkg: String): StrictChallenge? =
            runningBreak()?.let { challenge("allow:$pkg", it.strictness) }

        fun controller(scope: CoroutineScope): StrictChallengeController =
            StrictChallengeController(this, scope, analytics)

        /** The emergency unlock of [subject], updated every second while it waits. */
        @OptIn(ExperimentalCoroutinesApi::class)
        internal fun emergency(subject: String): Flow<EmergencyState> =
            emergencies
                .observe()
                .transformLatest { request ->
                    do {
                        val state = stateOf(request, subject)
                        emit(state)
                        if (state != EmergencyState.None) delay(TICK_MS)
                    } while (state != EmergencyState.None)
                }.distinctUntilChanged()

        internal suspend fun startEmergency(subject: String) {
            // A wait already under way is not started over.
            if (stateOf(emergencies.observe().first(), subject) != EmergencyState.None) return
            emergencies.start(EmergencyRequest(subject, monotonic.elapsedMs(), boots.count()))
        }

        /** True once, when the wait for [subject] is over. */
        internal suspend fun consumeEmergency(subject: String): Boolean {
            if (stateOf(emergencies.observe().first(), subject) != EmergencyState.Ready) return false
            emergencies.clear()
            return true
        }

        private fun stateOf(
            request: EmergencyRequest?,
            subject: String,
        ) = emergencyState(request, subject, monotonic.elapsedMs(), boots.count())

        private fun challenge(
            subject: String,
            level: Strictness,
        ) = if (level == Strictness.OFF) null else StrictChallenge(subject, level)

        private suspend fun runningBreak(): BreakSession? =
            breaks.observe().first()?.takeIf { clock.instant() < it.endsAt }

        private companion object {
            const val TICK_MS = 1_000L
        }
    }
