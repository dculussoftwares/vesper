package com.dculus.vesper.kids

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.LinkSession
import com.dculus.vesper.core.sync.LinkTokenRepository
import com.dculus.vesper.core.sync.LinkTokenStatus
import com.dculus.vesper.core.sync.LinkTokens
import com.dculus.vesper.kids.monitoring.PendingLinkStore
import com.dculus.vesper.kids.monitoring.SavedLinkSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.time.Clock
import javax.inject.Inject

/** What the Link (QR) screen shows. */
sealed interface KidsLinkState {
    /** Publishing the first token. */
    data object Loading : KidsLinkState

    /** The link code is [token]; [remaining] is the countdown text (`14:52`). */
    data class Waiting(
        val token: String,
        val remaining: String,
    ) : KidsLinkState {
        /** What the QR code holds. */
        val uri: String get() = LinkTokens.uri(token)
    }

    /** No token could be published (offline); the screen offers a retry. */
    data object Failed : KidsLinkState

    /** The parent scanned the code of [token]: move on to Consent. */
    data class Claimed(
        val token: String,
    ) : KidsLinkState
}

private sealed interface Outcome {
    data class Tick(
        val millisLeft: Long,
    ) : Outcome

    data object Claimed : Outcome

    data object Closed : Outcome
}

/**
 * Keeps a one-time link code on screen: publishes it, counts down, replaces it when it expires and reports
 * [KidsLinkState.Claimed] as soon as the token doc is claimed. The code is saved, so the same one comes back if the
 * process dies while the child is sending it from another app.
 */
@HiltViewModel
class KidsLinkViewModel
    @Inject
    constructor(
        private val tokens: LinkTokenRepository,
        private val deviceAuth: DeviceAuth,
        private val clock: Clock,
        private val store: PendingLinkStore,
    ) : ViewModel() {
        private val _state = MutableStateFlow<KidsLinkState>(KidsLinkState.Loading)
        val state: StateFlow<KidsLinkState> = _state.asStateFlow()

        private val retries = Channel<Unit>(Channel.CONFLATED)

        init {
            viewModelScope.launch {
                while (!runCycle()) {
                    // A failed cycle waits for "Try again" instead of hammering Firestore while offline.
                    _state.value = KidsLinkState.Failed
                    retries.receive()
                    _state.value = KidsLinkState.Loading
                }
            }
        }

        fun retry() {
            retries.trySend(Unit)
        }

        /** Shows tokens until one is claimed (true) or none could be published or watched (false). */
        private suspend fun runCycle(): Boolean {
            var result: Boolean?
            do {
                val session = publish()
                // Expired unclaimed (null): publish a new one.
                result = if (session == null) false else watchSafely(session)
            } while (result == null)
            return result
        }

        /** Claimed (true), failed to watch (false) or expired unclaimed (null). */
        private suspend fun watchSafely(session: LinkSession): Boolean? =
            try {
                if (watch(session)) true else null
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // The token listener failed (denied, lost): the claim cannot be seen, so offer a retry.
                Timber.w(e, "Watching the link token failed")
                // A saved code that can no longer be read would fail again: the retry makes a new one.
                store.session = null
                false
            }

        private suspend fun publish(): LinkSession? {
            val uid = deviceAuth.ensureSignedIn() ?: return null
            // A saved code is still watched, so a claim made while this app was gone is noticed.
            val saved = store.session?.takeIf { it.uid == uid && it.expiresAtMillis > clock.millis() }
            return saved?.let { LinkSession(it.token, code = "", it.expiresAtMillis) } ?: create(uid)
        }

        private suspend fun create(uid: String): LinkSession? {
            store.session = null
            return tokens.create(uid)?.also { store.session = SavedLinkSession(it.token, it.expiresAtMillis, uid) }
        }

        /** True when [session] was claimed, false when it ran out or was already answered. */
        private suspend fun watch(session: LinkSession): Boolean {
            val ticks: Flow<Outcome> =
                flow {
                    while (true) {
                        val left = session.expiresAtMillis - clock.millis()
                        emit(Outcome.Tick(left))
                        if (left <= 0) return@flow
                        delay(TICK_MILLIS)
                    }
                }
            val claims: Flow<Outcome> =
                tokens
                    .observe(session.token)
                    .filter { it != LinkTokenStatus.OPEN }
                    .map { if (it == LinkTokenStatus.CLAIMED) Outcome.Claimed else Outcome.Closed }
            val last =
                merge(ticks, claims)
                    .onEach { outcome ->
                        if (outcome is Outcome.Tick) {
                            _state.value =
                                KidsLinkState.Waiting(
                                    session.token,
                                    LinkTokens.formatRemaining(outcome.millisLeft),
                                )
                        }
                    }.first { (it is Outcome.Tick && it.millisLeft <= 0) || it !is Outcome.Tick }
            // A phone that slept past the deadline may wake with the expiry tick before the claim snapshot: the parent
            // can only claim in time (the function checks), so a claim that shows up shortly after is still valid.
            val claimed =
                last is Outcome.Claimed || (last is Outcome.Tick && wasClaimedJustAfterExpiry(session))
            if (claimed) _state.value = KidsLinkState.Claimed(session.token) else store.session = null
            return claimed
        }

        private suspend fun wasClaimedJustAfterExpiry(session: LinkSession): Boolean =
            withTimeoutOrNull(LATE_CLAIM_GRACE_MILLIS) {
                tokens.observe(session.token).first { it == LinkTokenStatus.CLAIMED }
            } != null

        private companion object {
            const val TICK_MILLIS = 1000L
            const val LATE_CLAIM_GRACE_MILLIS = 2000L
        }
    }
