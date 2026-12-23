package com.dculus.vesper.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.blocking.engine.BlockAllowlistProvider
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.usage.InstalledAppsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One app of the list and whether the person always allows it. */
internal data class AllowedAppUi(
    val pkg: String,
    val label: String,
    val allowed: Boolean,
)

@HiltViewModel
class AlwaysAllowedViewModel
    @Inject
    constructor(
        installed: InstalledAppsRepository,
        allowlist: BlockAllowlistProvider,
        private val settings: SettingsRepository,
    ) : ViewModel() {
        /** The apps to choose from, A to Z; null while loading. Apps that are never blocked are left out. */
        internal val apps: StateFlow<List<AllowedAppUi>?> =
            combine(
                installed
                    .observeLaunchableApps()
                    .map { all ->
                        val alwaysOpen = allowlist.allowlist()
                        all.filterNot { it.pkg in alwaysOpen }
                    }.flowOn(Dispatchers.Default),
                settings.alwaysAllowedApps,
            ) { all, allowed ->
                all.map { AllowedAppUi(it.pkg, it.label, it.pkg in allowed) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

        fun setAllowed(
            pkg: String,
            allowed: Boolean,
        ) {
            viewModelScope.launch { settings.setAppAlwaysAllowed(pkg, allowed) }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
