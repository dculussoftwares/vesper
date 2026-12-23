package com.dculus.vesper.kids.monitoring

import com.dculus.vesper.core.blocking.engine.TemporaryAllowances
import com.dculus.vesper.core.sync.CommandContext
import com.dculus.vesper.core.sync.CommandHandler
import com.dculus.vesper.core.sync.CommandType
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.FamilyLimitsRepository
import com.dculus.vesper.core.sync.RemoteCommand
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/**
 * Keeps [FamilyRulesStore] equal to the parent's `devices/{id}/settings/limits` while the monitoring service runs,
 * and tells the parent's app that this build enforces them.
 */
class FamilyLimitsMirror
    @Inject
    internal constructor(
        private val remote: FamilyLimitsRepository,
        private val deviceAuth: DeviceAuth,
        private val store: FamilyRulesStore,
        private val mirror: ParentRulesMirror,
    ) {
        /** Runs until cancelled; listens again after a pause when the listener is denied or lost. */
        @Suppress("TooGenericExceptionCaught")
        suspend fun run(target: DeviceTarget) {
            while (deviceAuth.ensureSignedIn() == null) {
                Timber.w("Not mirroring limits yet: no anonymous sign-in")
                delay(CommandCadence.RETRY_MILLIS)
            }
            remote.reportSupport(target)
            while (true) {
                try {
                    remote.observeLimits(target).collect { limits ->
                        mirror.ifLinked(target) { store.setLimits(limits) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Limits listener lost; attaching again")
                }
                delay(CommandCadence.RETRY_MILLIS)
            }
        }
    }

/**
 * `BONUS_TIME`: without a package, extra minutes on the daily limit for the day (on this phone) the parent gave them;
 * with one, the app is open for that long, as for an approved request. Both are tied to the command id.
 */
class BonusTimeHandler
    @Inject
    internal constructor(
        private val store: FamilyRulesStore,
        private val allowances: TemporaryAllowances,
        private val mirror: ParentRulesMirror,
        private val clock: Clock,
    ) : CommandHandler {
        override val type = CommandType.BONUS_TIME

        override suspend fun handle(command: RemoteCommand) = error("Bonus time needs its command id")

        override suspend fun handle(
            command: RemoteCommand,
            context: CommandContext,
        ) = mirror.whileLinked {
            val bonus = command as RemoteCommand.BonusTime
            val pkg = bonus.pkg
            if (pkg == null) {
                val given = context.createdAtMillis?.let(Instant::ofEpochMilli) ?: clock.instant()
                store.addDayBonus(context.id, given.atZone(clock.zone).toLocalDate(), bonus.mins)
            } else {
                allowances.grant(pkg, store.appBonusUntil(context.id, pkg, bonus.mins))
            }
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class BonusTimeModule {
    @Binds
    @IntoSet
    abstract fun bonus(impl: BonusTimeHandler): CommandHandler
}
