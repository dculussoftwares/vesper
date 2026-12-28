package com.dculus.vesper.kids.monitoring

import android.content.Context
import androidx.core.content.edit
import com.dculus.vesper.core.sync.ApproveOutcome
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.LinkFailure
import com.dculus.vesper.core.sync.LinkHandshakeRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** The token this phone is answering "Allow" for. Plain preferences so it survives the process dying mid-answer. */
interface PendingLinkStore {
    var token: String?
}

@Singleton
internal class SharedPreferencesPendingLinkStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : PendingLinkStore {
        private val prefs = context.getSharedPreferences("kids_link", Context.MODE_PRIVATE)

        override var token: String?
            get() = prefs.getString(KEY, null)?.takeIf { it.isNotBlank() }
            // commit(): this must be on disk before the answer leaves, the process may die right after.
            set(value) {
                prefs.edit(commit = true) { if (value.isNullOrBlank()) remove(KEY) else putString(KEY, value) }
            }

        private companion object {
            const val KEY = "pending_token"
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PendingLinkModule {
    @Binds
    abstract fun bind(impl: SharedPreferencesPendingLinkStore): PendingLinkStore
}

/**
 * Closes the gap between the server creating the link and this phone saving it. "Allow" is remembered before it is
 * sent; if the app dies (or the reply is lost) before the link is saved, the next launch asks again. The server
 * answers a repeated "Allow" with the same link, and nothing is created twice.
 */
class PendingLink
    @Inject
    internal constructor(
        private val store: PendingLinkStore,
        private val handshake: LinkHandshakeRepository,
        private val linkStore: ParentLinkStore,
        private val monitoring: MonitoringControl,
        private val auth: DeviceAuth,
    ) {
        internal companion object {
            const val RECOVER_TIMEOUT_MILLIS = 8_000L
            const val DEFAULT_PARENT = "Parent"
        }

        fun begin(token: String) {
            store.token = token
        }

        fun clear() {
            store.token = null
        }

        /** True when an interrupted link was finished: this phone is linked now. */
        @Suppress("TooGenericExceptionCaught")
        suspend fun recover(): Boolean {
            val token = store.token
            if (token == null || linkStore.parentName != null) {
                clear()
                return false
            }
            return try {
                withTimeoutOrNull(RECOVER_TIMEOUT_MILLIS) {
                    auth.ensureSignedIn() ?: return@withTimeoutOrNull false
                    when (val result = handshake.answer(token, approve = true)) {
                        is ApproveOutcome.Linked -> {
                            // Parent name last: the monitoring service treats a non-blank name as "linked".
                            linkStore.parentUid = result.parentUid
                            linkStore.deviceId = result.deviceId
                            linkStore.parentName = result.parentName.ifBlank { null } ?: DEFAULT_PARENT
                            clear()
                            monitoring.sync()
                            true
                        }

                        ApproveOutcome.Declined -> {
                            clear()
                            false
                        }

                        is ApproveOutcome.Failed -> {
                            // Offline: ask again next launch. Anything else means there is nothing to finish.
                            if (result.reason != LinkFailure.Network && result.reason != LinkFailure.Other) clear()
                            false
                        }
                    }
                } ?: false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Finishing an interrupted link failed")
                false
            }
        }
    }
