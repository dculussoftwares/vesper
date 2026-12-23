package com.dculus.vesper.feature.block

import com.dculus.vesper.core.data.repository.CategoryAppsSource
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.sync.ParentDeviceBlocks
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.Collator
import javax.inject.Inject

/** One tile of the wizard's app grid. [todayMins] is the time spent in the app today. */
data class TargetApp(
    val pkg: String,
    val label: String,
    val todayMins: Int,
    /** The category a block can cover this app with; null on a child's phone. */
    val category: AppCategory? = null,
)

/** The apps a block can cover on a target. */
interface TargetAppsProvider {
    fun apps(target: BlockTarget): Flow<List<TargetApp>>
}

/**
 * This phone: the launchable apps (M3-02 catalog) with today's usage, A to Z so tiles never move while
 * the usage refreshes. A child phone: the apps it reported to Firestore.
 */
class DefaultTargetAppsProvider
    @Inject
    constructor(
        private val installedApps: InstalledAppsRepository,
        private val usage: UsageRepository,
        private val deviceBlocks: ParentDeviceBlocks,
        private val child: ChildPhone,
        private val categories: CategoryAppsSource,
    ) : TargetAppsProvider {
        override fun apps(target: BlockTarget): Flow<List<TargetApp>> =
            when (target) {
                BlockTarget.ThisPhone -> {
                    val collator = Collator.getInstance()
                    combine(
                        installedApps.observeLaunchableApps(),
                        usage.today(),
                        categories.observe(),
                    ) { installed, today, byCategory ->
                        val minsByPkg = today.apps.associate { it.pkg to it.mins }
                        val categoryOf =
                            byCategory.installed.flatMap { (category, pkgs) -> pkgs.map { it to category } }.toMap()
                        installed
                            .map { TargetApp(it.pkg, it.label, minsByPkg[it.pkg] ?: 0, categoryOf[it.pkg]) }
                            .sortedWith(compareBy(collator) { it.label })
                    }
                }

                is BlockTarget.Device -> {
                    // The apps the child phone reported (`devices/{id}/apps`) with the usage it reported for today.
                    val collator = Collator.getInstance()
                    combine(
                        deviceBlocks.observeApps(target.deviceId),
                        child.observe(target.deviceId),
                    ) { apps, c ->
                        apps
                            .map { TargetApp(it.pkg, it.label, c.today[it.pkg]?.first ?: 0) }
                            .sortedWith(compareBy(collator) { it.label })
                    }
                }
            }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class BlockModule {
    @Binds
    abstract fun targetApps(impl: DefaultTargetAppsProvider): TargetAppsProvider
}
