package com.dculus.vesper.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.navigation.MainGraph
import com.dculus.vesper.core.navigation.OnboardingGraph
import com.dculus.vesper.role.AppRole
import com.dculus.vesper.role.RoleStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The graph the app opens on. [route] is the type-safe route object passed to `NavHost`. */
enum class StartGraph(
    val route: Any,
) {
    ONBOARDING(OnboardingGraph),
    MAIN(MainGraph),
}

internal fun startGraphFor(onboardingComplete: Boolean): StartGraph =
    if (onboardingComplete) StartGraph.MAIN else StartGraph.ONBOARDING

/**
 * Picks the start graph from the `onboardingComplete` flag; `null` until it has loaded (splash stays up).
 * Only the first value per role counts: finishing onboarding or signing out must not rebuild the NavHost.
 */
@HiltViewModel
class AppStartViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val consentController: AnalyticsConsentController,
        private val analytics: Analytics,
        private val roles: RoleStore,
    ) : ViewModel() {
        /** `null` until loaded (splash stays up); [AnalyticsConsent.UNDECIDED] shows the consent screen first. */
        val consent: StateFlow<AnalyticsConsent?> =
            consentController.consent.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        init {
            analytics.track(AnalyticsEvents.APP_OPEN) // dropped unless sharing is on
        }

        fun shareStats() {
            viewModelScope.launch { consentController.grant() }
        }

        fun declineStats() {
            viewModelScope.launch { consentController.decline() }
        }

        /**
         * The parent side's start graph: read when this becomes a parent's phone (at launch, or after a switch from a
         * child's phone, whose setup flag was cleared) and then fixed, so finishing onboarding or signing out never
         * rebuilds the NavHost. `null` while the phone is a child's: the Kids screens start themselves.
         */
        val startGraph: StateFlow<StartGraph?> =
            roles.role
                .map { it == AppRole.CHILD }
                .distinctUntilChanged()
                .transformLatest { child ->
                    emit(if (child) null else startGraphFor(settings.settings.first().onboardingComplete))
                }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /** Remembers that onboarding is done (the last onboarding step). */
        fun completeOnboarding() {
            viewModelScope.launch { settings.setOnboardingComplete(true) }
        }
    }
