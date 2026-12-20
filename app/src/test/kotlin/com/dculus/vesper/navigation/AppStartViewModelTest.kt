package com.dculus.vesper.navigation

import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.model.AppSettings
import com.dculus.vesper.core.navigation.MainGraph
import com.dculus.vesper.core.navigation.OnboardingGraph
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.role.AppRole
import com.dculus.vesper.role.FakeRoleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AppStartViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun settings(complete: Boolean = false) = FakeSettingsRepository(AppSettings(onboardingComplete = complete))

    @Test
    fun startGraphFollowsTheFlag() {
        assertEquals(StartGraph.ONBOARDING, startGraphFor(false))
        assertEquals(StartGraph.MAIN, startGraphFor(true))
    }

    @Test
    fun routesAreTheTypeSafeGraphObjects() {
        assertEquals(OnboardingGraph, StartGraph.ONBOARDING.route)
        assertEquals(MainGraph, StartGraph.MAIN.route)
    }

    @Test
    fun incompleteOnboardingStartsOnboarding() {
        assertEquals(
            StartGraph.ONBOARDING,
            AppStartViewModel(settings(false), NoAnalytics, NoAnalytics, FakeRoleStore()).startGraph.value,
        )
    }

    @Test
    fun completedOnboardingStartsMain() {
        assertEquals(
            StartGraph.MAIN,
            AppStartViewModel(settings(true), NoAnalytics, NoAnalytics, FakeRoleStore()).startGraph.value,
        )
    }

    @Test
    fun completingOnboardingSavesTheFlagButKeepsTheStartGraph() {
        val repository = settings(false)
        val viewModel = AppStartViewModel(repository, NoAnalytics, NoAnalytics, FakeRoleStore())
        viewModel.completeOnboarding()
        assertEquals(true, runBlocking { repository.settings.first().onboardingComplete })
        assertEquals(StartGraph.ONBOARDING, viewModel.startGraph.value)
    }

    @Test
    fun aChildPhoneHasNoParentStartGraph() {
        val roles = FakeRoleStore(AppRole.CHILD)
        val viewModel = AppStartViewModel(settings(true), NoAnalytics, NoAnalytics, roles)
        assertEquals(null, viewModel.startGraph.value)
    }

    @Test
    fun switchingBackToParentReadsTheClearedSetupFlag() {
        val roles = FakeRoleStore(AppRole.CHILD)
        val repository = settings(true)
        val viewModel = AppStartViewModel(repository, NoAnalytics, NoAnalytics, roles)
        runBlocking { repository.setOnboardingComplete(false) }
        roles.set(AppRole.PARENT)
        assertEquals(StartGraph.ONBOARDING, viewModel.startGraph.value)
    }
}
