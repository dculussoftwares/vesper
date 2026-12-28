package com.dculus.vesper.navigation

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.AppSettings
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.navigation.Account
import com.dculus.vesper.core.navigation.Block
import com.dculus.vesper.core.navigation.BlockWizard
import com.dculus.vesper.core.navigation.Devices
import com.dculus.vesper.core.navigation.Home
import com.dculus.vesper.core.navigation.Insights
import com.dculus.vesper.core.navigation.LinkAdd
import com.dculus.vesper.core.navigation.LinkConfirm
import com.dculus.vesper.core.navigation.LinkScan
import com.dculus.vesper.core.navigation.PermissionSetup
import com.dculus.vesper.core.navigation.Permissions
import com.dculus.vesper.core.navigation.RemoteDevice
import com.dculus.vesper.core.navigation.SignIn
import com.dculus.vesper.core.navigation.Welcome
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.FakeAccountDeletionRepository
import com.dculus.vesper.core.sync.FakeAuthRepository
import com.dculus.vesper.core.sync.FakeCommandRepository
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.sync.FakeDeviceUnlinkRepository
import com.dculus.vesper.core.sync.FakeFamilyLimitsRepository
import com.dculus.vesper.core.sync.FakeLinkHandshakeRepository
import com.dculus.vesper.core.sync.FakeRemoteDeviceRepository
import com.dculus.vesper.core.sync.FakeRequestDecisionRepository
import com.dculus.vesper.core.sync.ParentDeviceBlocks
import com.dculus.vesper.core.testing.FakeAccountProfileRepository
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.testing.TestClock
import com.dculus.vesper.core.testing.testStrictGate
import com.dculus.vesper.core.ui.components.BLOCKING_OFF_BUTTON_TAG
import com.dculus.vesper.core.ui.components.BLOCKING_OFF_CARD_TAG
import com.dculus.vesper.core.ui.components.NavPlaceholderScreen
import com.dculus.vesper.core.ui.components.SF_PLACEHOLDER_LIST_TAG
import com.dculus.vesper.core.ui.components.V5_TAB_BAR_TAG
import com.dculus.vesper.core.ui.components.v5TabTag
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.usage.DayUsageStats
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageAccess
import com.dculus.vesper.core.usage.UsageAverages
import com.dculus.vesper.core.usage.UsageRepository
import com.dculus.vesper.feature.account.AccountViewModel
import com.dculus.vesper.feature.block.BlockViewModel
import com.dculus.vesper.feature.block.ChildPhone
import com.dculus.vesper.feature.block.TargetApp
import com.dculus.vesper.feature.block.TargetAppsProvider
import com.dculus.vesper.feature.block.WizardViewModel
import com.dculus.vesper.feature.devices.DevicesViewModel
import com.dculus.vesper.feature.devices.FamilyLimitsViewModel
import com.dculus.vesper.feature.devices.LinkAddViewModel
import com.dculus.vesper.feature.devices.LinkConfirmViewModel
import com.dculus.vesper.feature.devices.LinkRequest
import com.dculus.vesper.feature.devices.RemoteDeviceViewModel
import com.dculus.vesper.feature.home.HomeViewModel
import com.dculus.vesper.feature.onboarding.PermissionsViewModel
import com.dculus.vesper.feature.onboarding.SignInViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.dculus.vesper.core.model.Permissions as CorePermissions

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class AppNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController

    private val idleUsage =
        object : UsageRepository {
            override fun today() = flowOf(DayUsageStats.empty(LocalDate.of(2026, 10, 6)))

            override fun requestRefresh() = Unit

            override fun day(date: LocalDate) = emptyFlow<DayUsageStats?>()

            override fun averages() = flowOf(UsageAverages.NONE)

            override fun blockedToday() = flowOf(0)

            override suspend fun backfill() = Unit
        }

    private val blocks = FakeBlockRepository()

    /** Nothing granted: a fresh install. */
    private val fakePermissions =
        FakePermissionsRepository(
            CorePermissions(usage = false, accessibility = false, overlay = false, notifications = false),
        )
    private val blockViewModel =
        BlockViewModel(
            blocks,
            FakeLinkedDevicesRepository(),
            object : InstalledAppsRepository {
                override fun observeLaunchableApps() = flowOf(emptyList<AppInfo>())
            },
            FakeSettingsRepository(),
            FakeLockedAppsRepository(),
            idleUsage,
            ParentDeviceBlocks(FakeAuthRepository(), FakeDeviceBlocksRepository()),
            ChildPhone(
                FakeAuthRepository(),
                FakeRemoteDeviceRepository(),
                CommandSender(FakeCommandRepository()),
                FakeLinkedDevicesRepository(),
                TestClock(),
            ),
            testStrictGate(),
            fakePermissions,
            FakeBreakRepository(),
            TestClock(),
        )

    private val signInViewModel = SignInViewModel(FakeAuthRepository(), FakeSettingsRepository(), SavedStateHandle())
    private val permissionsViewModel =
        PermissionsViewModel(
            fakePermissions,
            FakeSettingsRepository(),
            FakeAccountProfileRepository(),
            Clock.systemUTC(),
        )
    private val linkAddViewModel = LinkAddViewModel(FakeAuthRepository())
    private val linkConfirmViewModel =
        LinkConfirmViewModel(
            SavedStateHandle(mapOf("token" to "token")),
            FakeLinkHandshakeRepository(),
            Clock.systemUTC(),
        )
    private val devicesViewModel = DevicesViewModel(FakeLinkedDevicesRepository())
    private val remoteDeviceViewModel =
        RemoteDeviceViewModel(
            SavedStateHandle(mapOf("deviceId" to "device")),
            FakeLinkedDevicesRepository(),
            FakeRemoteDeviceRepository(),
            CommandSender(FakeCommandRepository()),
            FakeDeviceUnlinkRepository(),
            FakeRequestDecisionRepository(),
            FakeAuthRepository(),
            Clock.systemUTC(),
        )
    private val familyLimitsViewModel =
        FamilyLimitsViewModel(
            SavedStateHandle(mapOf("deviceId" to "device")),
            FakeLinkedDevicesRepository(),
            FakeFamilyLimitsRepository(),
            FakeRemoteDeviceRepository(),
            CommandSender(FakeCommandRepository()),
            FakeAuthRepository(),
            Clock.systemUTC(),
        )
    private val accountAuth = FakeAuthRepository()
    private val accountViewModel =
        AccountViewModel(
            accountAuth,
            fakePermissions,
            EngineHealthMonitor(Clock.systemUTC()),
            FakeAccountDeletionRepository(accountAuth) {},
            FakeSettingsRepository(),
            Clock.systemUTC(),
        )
    private val homeBreaks = FakeBreakRepository(Clock.systemUTC())
    private val homeViewModel =
        HomeViewModel(
            homeBreaks,
            Clock.systemUTC(),
            idleUsage,
            object : UsageAccess {
                override fun isGranted() = true

                override fun settingsIntent() = Intent()
            },
            blocks,
            object : InstalledAppsRepository {
                override fun observeLaunchableApps() = flowOf(emptyList<AppInfo>())
            },
            FakeLinkedDevicesRepository(),
            FakeAccountProfileRepository(),
            FakeSettingsRepository(),
            testStrictGate(),
            FakeLockedAppsRepository(),
            fakePermissions,
        )
    private val wizardViewModel =
        WizardViewModel(
            SavedStateHandle(),
            object : TargetAppsProvider {
                override fun apps(target: BlockTarget) =
                    flowOf(listOf(TargetApp("com.instagram.android", "Instagram", 0)))
            },
            FakeLinkedDevicesRepository(),
            blocks,
            ParentDeviceBlocks(FakeAuthRepository(), FakeDeviceBlocksRepository()),
            Clock.systemUTC(),
            testStrictGate(),
            fakePermissions,
        )

    private fun launch(
        startGraph: StartGraph = StartGraph.MAIN,
        takeLink: () -> String? = { null },
    ) {
        composeRule.setContent {
            navController = rememberNavController()
            VesperTheme {
                VesperNavigation(
                    startGraph = startGraph,
                    navController = navController,
                    blockViewModel = { blockViewModel },
                    wizardViewModel = { wizardViewModel },
                    insightsContent = { NavPlaceholderScreen(title = "Insights") },
                    homeViewModel = { homeViewModel },
                    signInViewModel = { signInViewModel },
                    permissionsViewModel = { permissionsViewModel },
                    accountViewModel = { accountViewModel },
                    linkAddViewModel = { linkAddViewModel },
                    linkConfirmViewModel = { linkConfirmViewModel },
                    devicesViewModel = { devicesViewModel },
                    remoteDeviceViewModel = { remoteDeviceViewModel },
                    familyLimitsViewModel = { familyLimitsViewModel },
                    takeLink = takeLink,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun navigate(route: Any) {
        composeRule.runOnUiThread { navController.navigate(route) }
        composeRule.waitForIdle()
    }

    private fun tab(tab: MainTab) = composeRule.onNodeWithTag(v5TabTag(tab.name))

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun currentIs(route: kotlin.reflect.KClass<*>) = navController.currentDestination?.hasRoute(route) == true

    private fun tabBarVisible() = composeRule.onAllNodesWithTag(V5_TAB_BAR_TAG).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun tabBarIsVisibleExactlyOnTabsRemoteDeviceAndAccount() {
        launch()
        val shown = listOf(Home, Block, Devices, Insights, RemoteDevice("device"), Account)
        val hidden = listOf(BlockWizard(), LinkAdd, LinkScan, LinkConfirm("token"), Welcome, SignIn(), Permissions)
        shown.forEach {
            navigate(it)
            assertTrue(tabBarVisible(), "tab bar should show on $it")
        }
        hidden.forEach {
            navigate(it)
            assertTrue(!tabBarVisible(), "tab bar should be hidden on $it")
        }
    }

    @Test
    fun switchingTabsKeepsScrollState() {
        launch()
        tab(MainTab.INSIGHTS).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SF_PLACEHOLDER_LIST_TAG).performScrollToIndex(20)
        tab(MainTab.HOME).performClick()
        composeRule.waitForIdle()
        tab(MainTab.INSIGHTS).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SF_PLACEHOLDER_LIST_TAG).assert(
            SemanticsMatcher("list is scrolled") {
                (it.config[SemanticsProperties.VerticalScrollAxisRange].value()) > 0f
            },
        )
    }

    @Test
    fun aBreakTapGoesHomeAndOpensTheSheet() {
        launch()
        navigate(Account)
        composeRule.runOnUiThread { navController.showBreak(sheet = true) }
        composeRule.waitForIdle()
        assertTrue(currentIs(Home::class))
        composeRule.onNodeWithText("Start 30 min break").assertExists()
    }

    @Test
    fun aBreakTapDuringABreakOnlyGoesHome() {
        launch()
        tab(MainTab.BLOCK).performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { navController.showBreak(sheet = false) }
        composeRule.waitForIdle()
        assertTrue(currentIs(Home::class))
        composeRule.onNodeWithText("Start 30 min break").assertDoesNotExist()
    }

    @Test
    fun backFromNonHomeTabGoesHome() {
        launch()
        tab(MainTab.BLOCK).performClick()
        composeRule.waitForIdle()
        tab(MainTab.INSIGHTS).performClick()
        composeRule.waitForIdle()
        pressBack()
        assertTrue(currentIs(Home::class), "back from a non-Home tab should land on Home")
        assertTrue(!composeRule.activity.isFinishing)
    }

    @Test
    fun backFromHomeExits() {
        launch()
        pressBack()
        assertTrue(composeRule.activity.isFinishing)
    }

    @Test
    fun reselectingATabPopsToItsRoot() {
        launch()
        tab(MainTab.DEVICES).performClick()
        composeRule.waitForIdle()
        navigate(RemoteDevice("device"))
        tab(MainTab.DEVICES).assertIsSelected()
        tab(MainTab.DEVICES).performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(Devices::class))
    }

    @Test
    fun tabStackIsSavedAndRestored() {
        launch()
        tab(MainTab.DEVICES).performClick()
        composeRule.waitForIdle()
        navigate(RemoteDevice("device"))
        tab(MainTab.BLOCK).performClick()
        composeRule.waitForIdle()
        tab(MainTab.DEVICES).performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(RemoteDevice::class), "Devices should restore its sub-screen")
    }

    @Test
    fun accountOpensFromHomeWithNoTabSelected() {
        launch()
        composeRule.onNodeWithContentDescription("Account").performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(Account::class))
        MainTab.entries.forEach { tab(it).assertIsNotSelected() }
        tab(MainTab.BLOCK).performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(Block::class))
    }

    @Test
    fun homeActionsLeadToTheWizardInsightsAndDevices() {
        launch()
        composeRule.onNodeWithTag("home_new_block").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(BlockWizard::class), "Block apps opens the wizard")
        pressBack()
        assertTrue(currentIs(Home::class))
        composeRule.onNodeWithTag("home_blocked_tile").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(Insights::class), "the hero tiles open Insights")
        tab(MainTab.HOME).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_list").performScrollToNode(hasTestTag("home_link_phone"))
        composeRule.onNodeWithTag("home_link_phone").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(LinkAdd::class), "the empty linked-phones state leads to the link flow")
    }

    @Test
    fun anOpenedLinkAsksFirstAndSurvivesOnboarding() {
        launch(StartGraph.ONBOARDING, takeLink = { "K7QM2XPD" })
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue without an account").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(Permissions::class) }
        composeRule.onNodeWithTag("perms_skip").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(LinkRequest::class) }
        // No account yet: the sign-in gate, nothing claimed. "Not now" leaves it.
        composeRule.onNodeWithTag("link_request_sign_in").assertIsDisplayed()
        composeRule.onNodeWithTag("link_request_dismiss").performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(Devices::class))
    }

    @Test
    fun onboardingRunsToHomeAndShowsNoTabBarUntilThen() {
        launch(StartGraph.ONBOARDING)
        assertTrue(currentIs(Welcome::class))
        assertTrue(!tabBarVisible())
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue without an account").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(Permissions::class) }
        composeRule.onNodeWithTag("perms_skip").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(Home::class) }
        assertTrue(currentIs(Home::class))
        assertTrue(tabBarVisible())
        assertEquals(null, navController.currentBackStack.value.firstOrNull { it.destination.hasRoute(Welcome::class) })
        composeRule.onNodeWithText("Blocking needs all 3. Finish in Account.").assertIsDisplayed()
    }

    @Test
    fun signingInFromAccountLeavesNoOldAccountUnderHome() {
        launch()
        composeRule.onNodeWithContentDescription("Account").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_sign_in").performClick()
        composeRule.waitUntil(5_000) { currentIs(SignIn::class) }
        composeRule.onNodeWithText("Continue without an account").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(Permissions::class) }
        composeRule.onNodeWithTag("perms_skip").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(Home::class) }
        assertTrue(currentIs(Home::class))
        assertEquals(null, navController.currentBackStack.value.firstOrNull { it.destination.hasRoute(Account::class) })
    }

    @Test
    fun deletingTheAccountShowsTheToastAndReturnsToWelcome() {
        kotlinx.coroutines.runBlocking { accountAuth.signInWithEmail("alex@example.com", "secret1") }
        launch()
        composeRule.onNodeWithContentDescription("Account").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_delete").performScrollTo().performClick()
        composeRule.onNodeWithTag("account_delete_confirm").performClick()
        composeRule.waitUntil(5_000) { currentIs(Welcome::class) }
        composeRule.onNodeWithText("Account and all data deleted.").assertIsDisplayed()
        assertEquals(null, navController.currentBackStack.value.firstOrNull { it.destination.hasRoute(Account::class) })
    }

    @Test
    fun onboardingWithAllThreePermissionsUpdatesLiveAndFinishesWithAllSetToast() {
        launch(StartGraph.ONBOARDING)
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Continue without an account").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { currentIs(Permissions::class) }
        composeRule.onNodeWithText("0 of 3 allowed").assertIsDisplayed()
        // "No thanks" on the disclosure leaves the row as Allow.
        composeRule.onNodeWithTag("perms_allow_accessibility").performClick()
        composeRule.onNodeWithTag("accessibility_disclosure_no").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0 of 3 allowed").assertIsDisplayed()
        // The user comes back from Settings with everything granted.
        fakePermissions.grantAll()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Start using Vesper").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Start using Vesper").performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(Home::class))
        composeRule.onNodeWithText("All set").assertIsDisplayed()
        composeRule.onAllNodesWithText("Blocking needs all 3. Finish in Account.").assertCountEquals(0)
    }

    /** From Home through the wizard to "Turn on block". */
    private fun turnOnABlock() {
        launch()
        composeRule.onNodeWithTag("home_new_block").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            wizardViewModel.next()
            wizardViewModel.next()
            wizardViewModel.next()
        }
        composeRule.waitForIdle()
    }

    private fun assertBackOnBlocks() {
        assertTrue(currentIs(Block::class))
        assertTrue(tabBarVisible())
        assertEquals(
            null,
            navController.currentBackStack.value.firstOrNull { it.destination.hasRoute(BlockWizard::class) },
        )
    }

    @Test
    fun aBlockThatCannotBeEnforcedOpensThePermissionsScreenAndBackReturnsToBlocks() {
        turnOnABlock()
        composeRule.waitUntil(5_000) { currentIs(PermissionSetup::class) }
        assertTrue(!tabBarVisible())
        composeRule.onAllNodesWithText("Block is on").assertCountEquals(0)

        pressBack()

        assertBackOnBlocks()
        composeRule.onNodeWithText("Blocking is still off").assertIsDisplayed()
        composeRule.onNodeWithTag(BLOCKING_OFF_CARD_TAG).assertIsDisplayed()
    }

    @Test
    fun grantingOnThePermissionsScreenReturnsToBlocksWithTheBlockOn() {
        turnOnABlock()
        composeRule.waitUntil(5_000) { currentIs(PermissionSetup::class) }

        fakePermissions.grantAll()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Done").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertBackOnBlocks()
        composeRule.onNodeWithText("Block is on").assertIsDisplayed()
        composeRule.onNodeWithTag(BLOCKING_OFF_CARD_TAG).assertDoesNotExist()
    }

    @Test
    fun aBlockThatCanBeEnforcedGoesStraightToBlocks() {
        fakePermissions.grantAll()
        turnOnABlock()
        assertBackOnBlocks()
        composeRule.onNodeWithText("Block is on").assertIsDisplayed()
    }

    @Test
    fun theWarningCardOnHomeOpensThePermissionsScreen() {
        kotlinx.coroutines.runBlocking { homeBreaks.start(30) }
        launch()
        composeRule.onNodeWithTag(BLOCKING_OFF_BUTTON_TAG).performClick()
        composeRule.waitForIdle()
        assertTrue(currentIs(PermissionSetup::class))
        pressBack()
        assertTrue(currentIs(Home::class))
    }
}
