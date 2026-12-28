package com.dculus.vesper.kids.monitoring

import android.content.Context
import androidx.core.content.edit
import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.blocking.permissions.PermissionChecks
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.sync.AlertPermission
import com.dculus.vesper.core.sync.ChildAlertsRepository
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.DeviceTarget
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The wire names of the permissions that [permissions] reports as off. Battery optimisation is informational. An
 * Accessibility switch that is on but whose service is dead counts as lost: blocking through it has stopped, and the
 * parent hears it as the same `accessibility` alert (the wire values are fixed by the Firestore rules).
 */
internal fun lostPermissions(permissions: Permissions): List<String> =
    buildList {
        if (!permissions.accessibilityWorking) add(AlertPermission.ACCESSIBILITY)
        if (!permissions.usage) add(AlertPermission.USAGE)
        if (!permissions.overlay) add(AlertPermission.OVERLAY)
        if (!permissions.notifications) add(AlertPermission.NOTIFICATIONS)
    }

/** Which permissions this phone has had granted at some point: only a granted one can be "lost". */
interface PermissionHistory {
    fun everGranted(): Set<String>

    fun markGranted(permissions: Collection<String>)
}

@Singleton
internal class SharedPreferencesPermissionHistory
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : PermissionHistory {
        private val prefs = context.getSharedPreferences("kids_permissions", Context.MODE_PRIVATE)

        @Synchronized
        override fun everGranted(): Set<String> = prefs.getStringSet(KEY, null).orEmpty().toSet()

        @Synchronized
        override fun markGranted(permissions: Collection<String>) {
            val known = everGranted()
            if (!known.containsAll(permissions)) prefs.edit { putStringSet(KEY, known + permissions) }
        }

        private companion object {
            const val KEY = "ever_granted"
        }
    }

/** How long a permission must stay off before the parent is told, in case Android only reports it off briefly. */
internal const val LOSS_CONFIRM_MILLIS = 10_000L

/** What one run of the watcher remembers between checks. */
internal class WatchState {
    /** Permissions already announced while they stay off. */
    val raised = mutableSetOf<String>()

    /** Permissions this run saw granted and not yet announced as lost: their next loss is a new one. */
    val sawGranted = mutableSetOf<String>()

    /** What the last read found switched on. */
    var granted = emptySet<String>()

    /** Permissions whose old alerts are already closed; cleared when one goes off again. */
    val resolved = mutableSetOf<String>()
}

/**
 * Tells the parent when this phone loses a permission blocking depends on. It checks on every heartbeat and straight
 * away when the accessibility service binds or unbinds. A permission that was never granted is not "lost" and raises
 * nothing, except while the phone cannot block in any mode: then the parent must hear that their rules do nothing, so
 * whatever the standard engine is missing (Usage access, Display over other apps, Notifications) is reported even if it
 * was never on. Accessibility is optional and only reported once it has been on. A new loss is read again after
 * [LOSS_CONFIRM_MILLIS] and ignored if it is back. A loss that lasts is announced when the watcher saw it happen; a
 * permission only found off (after a restart) is announced unless an alert for it is still open. A failed write is
 * tried again at the next check.
 */
class PermissionWatcher
    @Inject
    internal constructor(
        private val checks: PermissionChecks,
        private val health: EngineHealthMonitor,
        private val alerts: ChildAlertsRepository,
        private val deviceAuth: DeviceAuth,
        private val history: PermissionHistory,
    ) {
        /** Runs until cancelled. */
        suspend fun run(target: DeviceTarget) {
            while (deviceAuth.ensureSignedIn() == null) {
                Timber.w("Not watching permissions yet: no anonymous sign-in")
                delay(ReportCadence.RETRY_MILLIS)
            }
            val state = WatchState()
            val triggers: Flow<Unit> =
                merge(
                    flow {
                        while (true) {
                            emit(Unit)
                            delay(ReportCadence.HEARTBEAT_MILLIS)
                        }
                    },
                    // The service connecting or being switched off is the moment the user changed something.
                    health.health
                        .map { it.serviceBound }
                        .distinctUntilChanged()
                        .map { },
                )
            triggers.collect { check(target, state) }
        }

        @Suppress("TooGenericExceptionCaught")
        internal suspend fun check(
            target: DeviceTarget,
            state: WatchState,
        ) {
            var tampered = readTampered(state)
            resolveGranted(target, state)
            val unconfirmed = tampered.filterNot { it in state.raised }.toSet()
            if (unconfirmed.isNotEmpty()) {
                delay(LOSS_CONFIRM_MILLIS)
                // Only what was off in both reads: one lost during the wait gets its own wait at the next check.
                tampered = readTampered(state).filter { it in unconfirmed }
            }
            for (permission in tampered) {
                if (permission in state.raised) continue
                try {
                    alerts.raisePermissionLost(target, permission, newLoss = permission in state.sawGranted)
                    state.raised += permission
                    state.sawGranted -= permission
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Reporting a lost permission failed; will retry")
                }
            }
        }

        /** Closes the alerts of permissions that are on again, once per time they come back. */
        @Suppress("TooGenericExceptionCaught")
        private suspend fun resolveGranted(
            target: DeviceTarget,
            state: WatchState,
        ) {
            val back = state.granted - state.resolved
            if (back.isEmpty()) return
            try {
                alerts.resolve(target, back)
                state.resolved += back
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Reporting a restored permission failed; will retry")
            }
        }

        /**
         * Reads the permissions, remembers the granted ones and returns the lost ones. Every read updates [state], so a
         * permission seen back, even during the confirm wait, counts as a new loss if it goes off again.
         */
        private fun readTampered(state: WatchState): List<String> {
            val permissions = checks.read()
            // Switched on once, so a dead service is a loss and not a permission that was never granted.
            if (permissions.accessibilityStuck) history.markGranted(listOf(AlertPermission.ACCESSIBILITY))
            val lost = lostPermissions(permissions)
            val granted = ALL_PERMISSIONS - lost.toSet()
            history.markGranted(granted)
            state.sawGranted += granted
            state.granted = granted
            state.resolved.retainAll(granted)
            // A phone that cannot block at all is reported even for a permission that was never on.
            val cannotBlock = !permissions.canBlockInEitherMode
            val tampered =
                lost.filter {
                    it in history.everGranted() || (cannotBlock && it in STANDARD_ENGINE_PERMISSIONS)
                }
            state.raised.retainAll(tampered.toSet())
            return tampered
        }

        private companion object {
            val STANDARD_ENGINE_PERMISSIONS =
                setOf(AlertPermission.USAGE, AlertPermission.OVERLAY, AlertPermission.NOTIFICATIONS)

            val ALL_PERMISSIONS =
                setOf(
                    AlertPermission.ACCESSIBILITY,
                    AlertPermission.USAGE,
                    AlertPermission.OVERLAY,
                    AlertPermission.NOTIFICATIONS,
                )
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PermissionHistoryModule {
    @Binds
    abstract fun history(impl: SharedPreferencesPermissionHistory): PermissionHistory
}
