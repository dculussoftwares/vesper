package com.dculus.vesper.core.blocking.engine

import com.dculus.vesper.core.data.repository.CategoryApps
import com.dculus.vesper.core.data.repository.CategoryAppsSource
import com.dculus.vesper.core.data.repository.CategoryMemory
import com.dculus.vesper.core.usage.InstalledAppsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Categories of the launchable apps, without the ones that may never be blocked. Follows installs and removals
 * through [InstalledAppsRepository]; nothing is read again while the apps stay the same.
 */
class InstalledCategoryApps
    @Inject
    constructor(
        private val installedApps: InstalledAppsRepository,
        private val allowlist: BlockAllowlistProvider,
        private val memory: CategoryMemory,
    ) : CategoryAppsSource {
        override fun observe(): Flow<CategoryApps> =
            installedApps
                .observeLaunchableApps()
                .map { apps ->
                    val never = allowlist.allowlist()
                    val installed =
                        apps
                            .filter { it.category != null && it.pkg !in never }
                            .groupBy({ checkNotNull(it.category) }, { it.pkg })
                            .mapValues { it.value.toSet() }
                    val members = memory.remember(installed).mapValues { it.value - never }
                    CategoryApps(installed, members)
                }.distinctUntilChanged()
    }
