package com.dculus.vesper.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import androidx.navigation.navigation
import com.dculus.vesper.core.navigation.Devices
import com.dculus.vesper.core.navigation.Home
import com.dculus.vesper.core.navigation.LinkScan
import com.dculus.vesper.core.navigation.MainGraph
import com.dculus.vesper.core.navigation.OnboardingGraph
import com.dculus.vesper.core.ui.components.LocalTabBarPadding
import com.dculus.vesper.core.ui.components.PillTab
import com.dculus.vesper.core.ui.components.PillTabBar
import com.dculus.vesper.core.ui.components.ToastController
import com.dculus.vesper.core.ui.components.V5ToastHost
import com.dculus.vesper.core.ui.components.recordBackdrop
import com.dculus.vesper.core.ui.components.rememberPillTabBarBackdrop
import com.dculus.vesper.core.ui.components.rememberPillTabBarContentPadding
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5ScreenEnter
import com.dculus.vesper.core.ui.theme.v5ScreenExit
import com.dculus.vesper.feature.account.AccountViewModel
import com.dculus.vesper.feature.account.accountScreen
import com.dculus.vesper.feature.account.navigateToAccount
import com.dculus.vesper.feature.block.BlockViewModel
import com.dculus.vesper.feature.block.WizardViewModel
import com.dculus.vesper.feature.block.blockScreen
import com.dculus.vesper.feature.block.blockWizardScreen
import com.dculus.vesper.feature.block.closeBlockWizard
import com.dculus.vesper.feature.block.finishBlockWizard
import com.dculus.vesper.feature.block.navigateToBlockEditor
import com.dculus.vesper.feature.block.navigateToBlockWizard
import com.dculus.vesper.feature.devices.DevicesViewModel
import com.dculus.vesper.feature.devices.FamilyLimitsViewModel
import com.dculus.vesper.feature.devices.LinkAddViewModel
import com.dculus.vesper.feature.devices.LinkConfirmViewModel
import com.dculus.vesper.feature.devices.LinkRequest
import com.dculus.vesper.feature.devices.RemoteDeviceViewModel
import com.dculus.vesper.feature.devices.devicesScreen
import com.dculus.vesper.feature.devices.linkAddScreen
import com.dculus.vesper.feature.devices.linkConfirmScreen
import com.dculus.vesper.feature.devices.linkEnterScreen
import com.dculus.vesper.feature.devices.linkRequestScreen
import com.dculus.vesper.feature.devices.linkScanScreen
import com.dculus.vesper.feature.devices.navigateToLinkAdd
import com.dculus.vesper.feature.devices.navigateToLinkConfirm
import com.dculus.vesper.feature.devices.navigateToLinkEnter
import com.dculus.vesper.feature.devices.navigateToLinkRequest
import com.dculus.vesper.feature.devices.navigateToLinkScan
import com.dculus.vesper.feature.devices.navigateToRemoteDevice
import com.dculus.vesper.feature.devices.remoteDeviceScreen
import com.dculus.vesper.feature.home.HomeDestinations
import com.dculus.vesper.feature.home.HomeViewModel
import com.dculus.vesper.feature.home.homeScreen
import com.dculus.vesper.feature.home.openBreakSheet
import com.dculus.vesper.feature.insights.insightsScreen
import com.dculus.vesper.feature.onboarding.PermissionsViewModel
import com.dculus.vesper.feature.onboarding.SignInViewModel
import com.dculus.vesper.feature.onboarding.closePermissionSetup
import com.dculus.vesper.feature.onboarding.navigateToPermissionSetup
import com.dculus.vesper.feature.onboarding.navigateToSignIn
import com.dculus.vesper.feature.onboarding.onboardingGraph
import com.dculus.vesper.feature.onboarding.permissionSetupScreen
import com.dculus.vesper.widget.rememberPinWidgetAction
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.dculus.vesper.core.ui.R as UiR
import com.dculus.vesper.feature.block.R as BlockR

/** The whole app UI: the nav host plus the floating tab bar on the destinations that show it. */
@Composable
fun VesperNavigation(
    startGraph: StartGraph,
    modifier: Modifier = Modifier,
    onFinishOnboarding: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
    blockViewModel: (@Composable () -> BlockViewModel)? = null,
    wizardViewModel: (@Composable () -> WizardViewModel)? = null,
    insightsContent: (@Composable () -> Unit)? = null,
    homeViewModel: (@Composable () -> HomeViewModel)? = null,
    signInViewModel: (@Composable () -> SignInViewModel)? = null,
    permissionsViewModel: (@Composable () -> PermissionsViewModel)? = null,
    accountViewModel: (@Composable () -> AccountViewModel)? = null,
    linkAddViewModel: (@Composable () -> LinkAddViewModel)? = null,
    linkConfirmViewModel: (@Composable () -> LinkConfirmViewModel)? = null,
    devicesViewModel: (@Composable () -> DevicesViewModel)? = null,
    remoteDeviceViewModel: (@Composable () -> RemoteDeviceViewModel)? = null,
    familyLimitsViewModel: (@Composable () -> FamilyLimitsViewModel)? = null,
    onScreen: (String) -> Unit = {},
    takeLink: () -> String? = { null },
    onLinkAnswer: (token: String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val currentOnScreen by rememberUpdatedState(onScreen)
    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow
            .map { screenName(it.destination.route) }
            .distinctUntilChanged()
            .collect { name -> name?.let { currentOnScreen(it) } }
    }
    val toast = remember(scope) { ToastController(scope) }
    val destination = navController.currentBackStackEntryAsState().value?.destination
    val tabs = MainTab.entries.map { tab -> PillTab(tab.name, stringResource(tab.label)) }
    val showTabBar = destination.showsTabBar()
    val tabBarPadding = rememberPillTabBarContentPadding()
    val backdrop = rememberPillTabBarBackdrop()
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(VesperTheme.colors.background)
                .statusBarsPadding(),
    ) {
        // Tab screens draw under the floating bar (they pad their lists with LocalTabBarPadding); other screens
        // keep clear of the navigation bar themselves.
        Box(
            (if (showTabBar) Modifier.fillMaxSize() else Modifier.fillMaxSize().navigationBarsPadding())
                .recordBackdrop(backdrop),
        ) {
            CompositionLocalProvider(LocalTabBarPadding provides if (showTabBar) tabBarPadding else 0.dp) {
                AppNavHost(
                    navController,
                    startGraph,
                    onFinishOnboarding,
                    blockViewModel,
                    wizardViewModel,
                    insightsContent,
                    homeViewModel,
                    signInViewModel,
                    permissionsViewModel,
                    accountViewModel,
                    linkAddViewModel,
                    linkConfirmViewModel,
                    devicesViewModel,
                    remoteDeviceViewModel,
                    familyLimitsViewModel,
                    toast::show,
                    takeLink,
                    onLinkAnswer,
                )
            }
        }
        VesperTheme {
            V5ToastHost(toast, bottomOffset = if (showTabBar) TOAST_ABOVE_TAB_BAR else TOAST_ABOVE_NAV_BAR)
            if (showTabBar) {
                PillTabBar(
                    tabs = tabs,
                    selectedId = destination.selectedTab()?.name,
                    onSelect = { id -> navController.navigateToTab(MainTab.valueOf(id)) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    backdrop = backdrop,
                )
            }
        }
    }
}

/** A linked phone's screen from outside the Devices tab (Home, or a tapped push). */
internal fun NavController.openRemoteDevice(deviceId: String) {
    // Devices root underneath, so reselecting the Devices tab pops back to it.
    navigateToTab(MainTab.DEVICES)
    // A restored Devices stack may still hold an earlier phone: start from its root.
    popBackStack(Devices, inclusive = false)
    navigateToRemoteDevice(deviceId)
}

/** "Link this phone?" for an opened link, over the Devices tab. A newer link replaces what was there. */
internal fun NavController.openLinkRequest(token: String) {
    navigateToTab(MainTab.DEVICES)
    popBackStack(Devices, inclusive = false)
    navigateToLinkRequest(token)
}

/** Home, from a widget or tile tap, with the "Take a break" sheet when [sheet]. */
internal fun NavController.showBreak(sheet: Boolean) {
    navigateToTab(MainTab.HOME)
    if (sheet) openBreakSheet()
}

/** "com.dculus.vesper.core.navigation.RemoteDevice/{deviceId}" → "RemoteDevice": the screen, never its arguments. */
internal fun screenName(route: String?): String? =
    route
        ?.substringBefore('/')
        ?.substringBefore('?')
        ?.substringAfterLast('.')
        ?.takeIf { it.isNotBlank() }

private val TOAST_ABOVE_TAB_BAR = 96.dp
private val TOAST_ABOVE_NAV_BAR = 24.dp

@Composable
private fun AppNavHost(
    navController: NavHostController,
    startGraph: StartGraph,
    onFinishOnboarding: () -> Unit,
    blockViewModel: (@Composable () -> BlockViewModel)?,
    wizardViewModel: (@Composable () -> WizardViewModel)?,
    insightsContent: (@Composable () -> Unit)?,
    homeViewModel: (@Composable () -> HomeViewModel)?,
    signInViewModel: (@Composable () -> SignInViewModel)?,
    permissionsViewModel: (@Composable () -> PermissionsViewModel)?,
    accountViewModel: (@Composable () -> AccountViewModel)?,
    linkAddViewModel: (@Composable () -> LinkAddViewModel)?,
    linkConfirmViewModel: (@Composable () -> LinkConfirmViewModel)?,
    devicesViewModel: (@Composable () -> DevicesViewModel)?,
    remoteDeviceViewModel: (@Composable () -> RemoteDeviceViewModel)?,
    familyLimitsViewModel: (@Composable () -> FamilyLimitsViewModel)?,
    showToast: (String) -> Unit,
    takeLink: () -> String?,
    onLinkAnswer: (token: String) -> Unit,
) {
    val density = LocalDensity.current
    val addWidget = rememberPinWidgetAction()
    val enter = remember(density) { v5ScreenEnter(density) }
    val exit = remember { v5ScreenExit() }
    val blockOn = stringResource(BlockR.string.block_toast_on)
    val blockingStillOff = stringResource(UiR.string.sf_blocking_still_off)
    NavHost(
        navController = navController,
        startDestination = startGraph.route,
        enterTransition = { enter },
        exitTransition = { exit },
        popEnterTransition = { enter },
        popExitTransition = { exit },
    ) {
        onboardingGraph(
            navController = navController,
            signInViewModel = signInViewModel,
            permissionsViewModel = permissionsViewModel,
            onFinished = { toast ->
                onFinishOnboarding()
                showToast(toast)
                // Clears everything, so signing in from Account does not leave the old Account underneath the new Home.
                navController.navigate(MainGraph) { popUpTo(navController.graph.id) { inclusive = true } }
                // A pairing link that was opened before (or that asked for) this sign-in.
                takeLink()?.let(navController::openLinkRequest)
            },
        )
        navigation<MainGraph>(startDestination = Home) {
            homeScreen(
                destinations =
                    HomeDestinations(
                        onOpenAccount = { navController.navigateToAccount() },
                        onNewBlock = { navController.navigateToBlockWizard() },
                        onOpenInsights = { navController.navigateToTab(MainTab.INSIGHTS) },
                        onOpenBlock = { navController.navigateToTab(MainTab.BLOCK) },
                        onOpenDevices = { navController.navigateToTab(MainTab.DEVICES) },
                        onOpenDevice = {
                            navController.openRemoteDevice(it)
                        },
                        onLinkPhone = { navController.navigateToLinkAdd() },
                        onFinishSetup = { navController.navigateToPermissionSetup() },
                    ),
                viewModelProvider = homeViewModel,
            )
            blockScreen(
                onOpenWizard = { target, prefill -> navController.navigateToBlockWizard(target, prefill) },
                onEditBlock = { id, target -> navController.navigateToBlockEditor(id, target) },
                onFinishSetup = { navController.navigateToPermissionSetup() },
                viewModelProvider = blockViewModel,
            )
            blockWizardScreen(
                onClose = { navController.closeBlockWizard() },
                onFinish = { deviceId, message -> navController.finishBlockWizard(deviceId, message) },
                onNeedsSetup = {
                    // The Block tab first, so finishing the permissions screen or Back lands there.
                    if (navController.finishBlockWizard(null, null)) navController.navigateToPermissionSetup()
                },
                viewModelProvider = wizardViewModel,
            )
            permissionSetupScreen(
                onDone = { canBlock ->
                    if (navController.closePermissionSetup()) showToast(if (canBlock) blockOn else blockingStillOff)
                },
                viewModelProvider = permissionsViewModel,
            )
            devicesScreen(
                onLinkPhone = { navController.navigateToLinkAdd() },
                onOpenDevice = { navController.navigateToRemoteDevice(it) },
                viewModelProvider = devicesViewModel,
            )
            insightsScreen(insightsContent)
            accountScreen(
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigateToSignIn() },
                onDeleteFinish = { message ->
                    showToast(message)
                    // Everything is gone: back to Welcome with no old screens underneath.
                    navController.navigate(OnboardingGraph) { popUpTo(navController.graph.id) { inclusive = true } }
                },
                viewModelProvider = accountViewModel,
                onAddWidget = addWidget,
            )
            linkAddScreen(
                onBack = { navController.popBackStack() },
                onScan = { navController.navigateToLinkScan() },
                onSignIn = { navController.navigateToSignIn() },
                viewModelProvider = linkAddViewModel,
                onEnterCode = { navController.navigateToLinkEnter() },
            )
            linkEnterScreen(
                onBack = { navController.popBackStack() },
                // The code stays underneath, so Back from a failed link can correct it.
                onCode = { navController.navigateToLinkConfirm(it, navOptions { launchSingleTop = true }) },
            )
            linkRequestScreen(
                onDismiss = {
                    onLinkAnswer(it)
                    navController.popBackStack()
                },
                onContinue = {
                    onLinkAnswer(it)
                    navController.navigateToLinkConfirm(
                        it,
                        navOptions { popUpTo<LinkRequest> { inclusive = true } },
                    )
                },
                onSignIn = { navController.navigateToSignIn() },
                viewModelProvider = linkAddViewModel,
            )
            linkScanScreen(
                onBack = { navController.popBackStack() },
                // The scanner is replaced by the confirm step, so Back from there returns to "Link a child's phone".
                onScan = {
                    navController.navigateToLinkConfirm(
                        it,
                        navOptions { popUpTo<LinkScan> { inclusive = true } },
                    )
                },
                onMessage = showToast,
            )
            linkConfirmScreen(
                onBack = { navController.popBackStack() },
                onLinked = { _, message ->
                    showToast(message)
                    // The handshake is over: land on Family with no link steps underneath.
                    navController.navigateToTab(MainTab.DEVICES)
                    navController.popBackStack(Devices, inclusive = false)
                },
                viewModelProvider = linkConfirmViewModel,
            )
            remoteDeviceScreen(
                onBack = { navController.popBackStack() },
                onNewBlock = { navController.navigateToBlockWizard(target = it) },
                onMessage = showToast,
                viewModelProvider = remoteDeviceViewModel,
                familyViewModelProvider = familyLimitsViewModel,
            )
        }
    }
}
