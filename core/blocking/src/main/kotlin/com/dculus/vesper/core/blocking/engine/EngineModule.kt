package com.dculus.vesper.core.blocking.engine

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.blocking.evaluator.Decision
import com.dculus.vesper.core.blocking.screen.BlockDecisionSource
import com.dculus.vesper.core.blocking.screen.BlockPresenter
import com.dculus.vesper.core.blocking.screen.BlockScreenLauncher
import com.dculus.vesper.core.blocking.screen.CycleRuleMins
import com.dculus.vesper.core.blocking.screen.TimeBasedBlockDecisionSource
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.CategoryAppsSource
import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.time.Instant
import javax.inject.Inject
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EngineDispatcher

/**
 * Block screen decisions come from the engine's rule evaluation, so the screen finishes exactly when the rule
 * says so. Falls back to the end time while the engine has no inputs. [Lazy]: the engine depends on the launcher,
 * which depends on this source.
 */
class EngineBlockDecisionSource
    @Inject
    internal constructor(
        private val engine: Lazy<BlockingEngine>,
        private val fallback: TimeBasedBlockDecisionSource,
        private val blocks: BlockRepository,
        private val passes: PausePasses,
        private val analytics: Analytics,
    ) : BlockDecisionSource {
        override fun answerPause(
            pkg: String,
            opened: Boolean,
        ) {
            // Granted before the app is brought to the front, so the engine already lets it through there.
            if (opened) passes.grant(pkg)
            analytics.track(
                AnalyticsEvents.PAUSE_SHOWN_RESULT,
                mapOf(AnalyticsEvents.Props.RESULT to if (opened) "opened" else "left"),
            )
        }

        override suspend fun cycleRule(blockId: String?): CycleRuleMins? {
            val block = blockId?.let { blocks.get(it) }
            val use = block?.useMins
            val rest = block?.restMins
            return if (use != null && rest != null) CycleRuleMins(use, rest) else null
        }

        override suspend fun current(
            pkg: String,
            initial: Decision.Block,
            now: Instant,
        ): Decision = engine.get().decide(pkg, now) ?: fallback.current(pkg, initial, now)
    }

@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions") // one binding per collaborator
internal abstract class EngineModule {
    @Binds
    abstract fun decisionSource(impl: EngineBlockDecisionSource): BlockDecisionSource

    @Binds
    abstract fun engineRunner(impl: BlockingEngine): EngineRunner

    @Binds
    abstract fun receivers(impl: ScreenAndClockReceivers): ReceiverControl

    @Binds
    abstract fun presenter(impl: BlockScreenLauncher): BlockPresenter

    @Binds
    abstract fun usageProvider(impl: UsageStatsAppUsageProvider): AppUsageProvider

    @Binds
    abstract fun liveForeground(impl: ForegroundTimingUsage): LiveForegroundSource

    @Binds
    abstract fun recorder(impl: ForegroundTimingUsage): ForegroundTimeRecorder

    @Binds
    abstract fun allowlist(impl: AndroidBlockAllowlistProvider): BlockAllowlistProvider

    @Binds
    abstract fun categoryApps(impl: InstalledCategoryApps): CategoryAppsSource

    @Binds
    abstract fun cycleStore(impl: RoomCycleStateStore): CycleStateStore

    @Binds
    abstract fun breakEnd(impl: AndroidBreakNotifier): BreakEndNotifier

    /** Approved "more time" grants; the Kids app gives them, the engine reads them. */
    @Binds
    abstract fun allowances(impl: SharedPreferencesTemporaryAllowances): TemporaryAllowances

    @Binds
    abstract fun allowanceSource(impl: TemporaryAllowances): TemporaryAllowanceSource

    /** Empty in the phone app; the Kids app binds the parent's limits. */
    @BindsOptionalOf
    abstract fun familyRules(): FamilyRulesSource

    @Binds
    abstract fun eventLog(impl: RoomBlockEventLog): BlockEventLog

    companion object {
        @Provides
        @EngineDispatcher
        fun dispatcher(): CoroutineDispatcher = Dispatchers.Default

        @Provides
        fun monotonic(): MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() }

        @Provides
        fun boots(
            @ApplicationContext context: Context,
        ): BootCounter = BootCounter { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) }
    }
}
