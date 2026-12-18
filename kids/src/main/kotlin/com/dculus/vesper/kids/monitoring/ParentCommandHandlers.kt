package com.dculus.vesper.kids.monitoring

import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.FocusSession
import com.dculus.vesper.core.sync.CommandHandler
import com.dculus.vesper.core.sync.CommandType
import com.dculus.vesper.core.sync.DeviceBlocksRepository
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.RemoteCommand
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private val MAX_MIRRORED_FOCUS: Duration = Duration.ofHours(8).minusMinutes(5)

private fun ReportTargetStore.require(): DeviceTarget = checkNotNull(target) { "This phone is not linked" }

/**
 * Writes the full set of apps this phone locks to the device doc, queued before the command acknowledgement (one
 * client's writes reach the server in order), so the parent keeps seeing the lock after the command expires.
 */
private suspend fun reportLocked(
    lockedApps: LockedAppsRepository,
    remote: DeviceBlocksRepository,
    targets: ReportTargetStore,
) {
    val pkgs = lockedApps.observeByTarget(BlockTarget.ThisPhone).first().map { it.pkg }
    remote.setLockedApps(targets.require(), pkgs)
}

/** `BLOCK_APP`: locks the app until the parent unlocks it. Locking a locked app changes nothing. */
class BlockAppHandler
    @Inject
    internal constructor(
        private val lockedApps: LockedAppsRepository,
        private val remote: DeviceBlocksRepository,
        private val targets: ReportTargetStore,
        private val mirror: ParentRulesMirror,
    ) : CommandHandler {
        override val type = CommandType.BLOCK_APP

        override suspend fun handle(command: RemoteCommand) =
            mirror.whileLinked {
                lockedApps.lock((command as RemoteCommand.BlockApp).pkg, BlockTarget.ThisPhone)
                reportLocked(lockedApps, remote, targets)
            }
    }

/** `UNBLOCK_APP`: removes the lock. */
class UnblockAppHandler
    @Inject
    internal constructor(
        private val lockedApps: LockedAppsRepository,
        private val remote: DeviceBlocksRepository,
        private val targets: ReportTargetStore,
        private val mirror: ParentRulesMirror,
    ) : CommandHandler {
        override val type = CommandType.UNBLOCK_APP

        override suspend fun handle(command: RemoteCommand) =
            mirror.whileLinked {
                lockedApps.unlock((command as RemoteCommand.UnblockApp).pkg, BlockTarget.ThisPhone)
                reportLocked(lockedApps, remote, targets)
            }
    }

/**
 * `START_FOCUS`: everything except the always-allowed apps is blocked until the end, which is also mirrored to the
 * device doc so the parent sees it.
 */
class StartFocusHandler
    @Inject
    internal constructor(
        private val settings: SettingsRepository,
        private val remote: DeviceBlocksRepository,
        private val targets: ReportTargetStore,
        private val clock: Clock,
        private val mirror: ParentRulesMirror,
    ) : CommandHandler {
        override val type = CommandType.START_FOCUS

        override suspend fun handle(command: RemoteCommand) =
            mirror.whileLinked {
                val mins = (command as RemoteCommand.StartFocus).mins
                val target = targets.require()
                val now = clock.instant().truncatedTo(ChronoUnit.MILLIS)
                val session = FocusSession(now, now.plus(Duration.ofMinutes(mins.toLong())), mins)
                settings.setFocusSession(session)
                // `firestore.rules` refuse an end more than 8 h after the server's time, and this clock may run
                // ahead: the parent's copy of a very long session ends a few minutes early rather than not at all.
                remote.setFocusEndsAt(target, minOf(session.endsAt, now.plus(MAX_MIRRORED_FOCUS)))
            }
    }

/** `STOP_FOCUS`: ends the session on the phone and on the device doc. */
class StopFocusHandler
    @Inject
    internal constructor(
        private val settings: SettingsRepository,
        private val remote: DeviceBlocksRepository,
        private val targets: ReportTargetStore,
        private val mirror: ParentRulesMirror,
    ) : CommandHandler {
        override val type = CommandType.STOP_FOCUS

        override suspend fun handle(command: RemoteCommand) =
            mirror.whileLinked {
                val target = targets.require()
                settings.setFocusSession(null)
                remote.setFocusEndsAt(target, null)
            }
    }

/**
 * `LOCK_ALL`: everything except the always-allowed apps (the same allow list as a focus session) is blocked with no
 * end, until `UNLOCK_ALL`. The flag is stored on the phone (so it survives a reboot or process death) and mirrored to
 * the device doc so the parent sees it.
 */
class LockAllHandler
    @Inject
    internal constructor(
        private val settings: SettingsRepository,
        private val remote: DeviceBlocksRepository,
        private val targets: ReportTargetStore,
        private val mirror: ParentRulesMirror,
    ) : CommandHandler {
        override val type = CommandType.LOCK_ALL

        override suspend fun handle(command: RemoteCommand) =
            mirror.whileLinked {
                val target = targets.require()
                settings.setAllLocked(true)
                remote.setAllLocked(target, true)
            }
    }

/** `UNLOCK_ALL`: clears the flag on the phone and on the device doc. Unlocking an unlocked phone changes nothing. */
class UnlockAllHandler
    @Inject
    internal constructor(
        private val settings: SettingsRepository,
        private val remote: DeviceBlocksRepository,
        private val targets: ReportTargetStore,
        private val mirror: ParentRulesMirror,
    ) : CommandHandler {
        override val type = CommandType.UNLOCK_ALL

        override suspend fun handle(command: RemoteCommand) =
            mirror.whileLinked {
                val target = targets.require()
                settings.setAllLocked(false)
                remote.setAllLocked(target, false)
            }
    }

/** `SYNC_BLOCKS`: fetches the blocks from the server now instead of waiting for the listener. */
class SyncBlocksHandler
    @Inject
    internal constructor(
        private val mirror: ParentRulesMirror,
        private val targets: ReportTargetStore,
    ) : CommandHandler {
        override val type = CommandType.SYNC_BLOCKS

        override suspend fun handle(command: RemoteCommand) = mirror.syncNow(targets.require())
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ParentCommandHandlersModule {
    @Binds
    @IntoSet
    abstract fun blockApp(impl: BlockAppHandler): CommandHandler

    @Binds
    @IntoSet
    abstract fun unblockApp(impl: UnblockAppHandler): CommandHandler

    @Binds
    @IntoSet
    abstract fun startFocus(impl: StartFocusHandler): CommandHandler

    @Binds
    @IntoSet
    abstract fun stopFocus(impl: StopFocusHandler): CommandHandler

    @Binds
    @IntoSet
    abstract fun lockAll(impl: LockAllHandler): CommandHandler

    @Binds
    @IntoSet
    abstract fun unlockAll(impl: UnlockAllHandler): CommandHandler

    @Binds
    @IntoSet
    abstract fun syncBlocks(impl: SyncBlocksHandler): CommandHandler
}
