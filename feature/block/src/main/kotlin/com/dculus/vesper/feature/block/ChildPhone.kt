package com.dculus.vesper.feature.block

import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.model.localDate
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.DeliveryState
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.sync.RemoteDeviceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

private const val TICK_MILLIS = 60_000L

/** What the parent knows about a child phone's use today and its manually locked apps. */
data class ChildUsage(
    /** Minutes and opens of today's usage per package; empty when the phone reported none for today. */
    val today: Map<String, Pair<Int, Int>> = emptyMap(),
    /** Packages the parent has locked on the phone (from the lock and unlock commands sent). */
    val locked: Set<String> = emptySet(),
)

/** The parent's per-app usage, lock state and lock commands for one child phone. */
class ChildPhone
    @Inject
    constructor(
        private val auth: AuthRepository,
        private val remote: RemoteDeviceRepository,
        private val sender: CommandSender,
        private val devices: LinkedDevicesRepository,
        private val clock: Clock,
    ) {
        /** Today's usage: the newest usage day counts only when it is the phone's own today (its reported offset). */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun observe(deviceId: String): Flow<ChildUsage> =
            auth.currentUser
                .map { it?.uid }
                .distinctUntilChanged()
                .flatMapLatest { uid ->
                    if (uid == null) {
                        flowOf(ChildUsage())
                    } else {
                        val target = DeviceTarget(uid, deviceId)
                        val usage = remote.observeLatestUsage(target).catchTo(null, "usage")
                        val locked = remote.observeLocked(target).catchTo(emptySet(), "locks")
                        val date =
                            combine(
                                devices.observeAll().map { list ->
                                    list.firstOrNull { it.id == deviceId }
                                },
                                ticks(),
                            ) { d, now ->
                                d.localDate(now, clock.zone).toString()
                            }.distinctUntilChanged()
                        combine(usage, locked, date) { u, l, today ->
                            val mins =
                                if (u != null && u.date == today) {
                                    u.apps.associate { it.pkg to (it.mins to it.opens) }
                                } else {
                                    emptyMap()
                                }
                            ChildUsage(mins, l)
                        }
                    }
                }

        /** The packages locked on the phone right now (see [ChildUsage.locked]). Throws when nobody is signed in. */
        suspend fun locked(deviceId: String): Set<String> = remote.observeLocked(target(deviceId)).first()

        /**
         * Sends the lock or unlock of [pkg] to the child phone and returns how delivery goes; it applies when the
         * phone is back online. Throws when nobody is signed in.
         */
        suspend fun setLocked(
            deviceId: String,
            pkg: String,
            locked: Boolean,
        ): Flow<DeliveryState> =
            sender.send(
                target(deviceId),
                if (locked) RemoteCommand.BlockApp(pkg) else RemoteCommand.UnblockApp(pkg),
            )

        private suspend fun target(deviceId: String): DeviceTarget {
            val uid = checkNotNull(auth.currentUser.first()?.uid) { "No parent account is signed in" }
            return DeviceTarget(uid, deviceId)
        }

        private fun ticks(): Flow<Instant> =
            flow {
                while (true) {
                    emit(clock.instant())
                    delay(TICK_MILLIS)
                }
            }

        private fun <T> Flow<T>.catchTo(
            fallback: T,
            what: String,
        ): Flow<T> =
            catch {
                Timber.w(it, "Could not read the child's %s", what)
                emit(fallback)
            }
    }
