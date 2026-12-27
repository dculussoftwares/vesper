package com.dculus.vesper.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.dculus.vesper.core.navigation.OnboardingGraph
import com.dculus.vesper.core.navigation.PermissionSetup
import com.dculus.vesper.core.navigation.Permissions
import com.dculus.vesper.core.navigation.SignIn
import com.dculus.vesper.core.navigation.Welcome

fun NavController.navigateToOnboarding(navOptions: NavOptions? = null) = navigate(OnboardingGraph, navOptions)

fun NavController.navigateToSignIn(
    createAccount: Boolean = false,
    navOptions: NavOptions? = null,
) = navigate(SignIn(createAccount), navOptions)

fun NavController.navigateToPermissions(navOptions: NavOptions? = null) = navigate(Permissions, navOptions)

/** Opens the permissions screen over the current one (see [permissionSetupScreen]). */
fun NavController.navigateToPermissionSetup() = navigate(PermissionSetup) { launchSingleTop = true }

/** Leaves [permissionSetupScreen]; false, doing nothing, when it is not on top (a double tap). */
fun NavController.closePermissionSetup(): Boolean =
    currentDestination?.hasRoute<PermissionSetup>() == true && popBackStack()

/**
 * The onboarding permissions screen, opened after onboarding because nothing can block. Finishing it and Back both
 * call [onDone] with whether Vesper can block now. It changes no onboarding state and counts no onboarding event.
 */
fun NavGraphBuilder.permissionSetupScreen(
    onDone: (canBlock: Boolean) -> Unit,
    viewModelProvider: (@Composable () -> PermissionsViewModel)? = null,
) {
    composable<PermissionSetup> {
        val viewModel = viewModelProvider?.invoke() ?: hiltViewModel()
        val done = { onDone(viewModel.canBlock()) }
        // Before the route, so a sheet it opens takes Back first.
        BackHandler(onBack = done)
        PermissionsRoute(onFinish = { _, _ -> done() }, setup = true, viewModel = viewModel)
    }
}

/**
 * The onboarding graph: Welcome, SignIn, Permissions. [onFinished] runs after the last step with the toast to show
 * on the next screen ("All set, {name}" when all four permissions are on). The view-model parameters are null to
 * use Hilt (navigation tests run without it).
 */
fun NavGraphBuilder.onboardingGraph(
    navController: NavController,
    onFinished: (toast: String) -> Unit,
    signInViewModel: (@Composable () -> SignInViewModel)? = null,
    permissionsViewModel: (@Composable () -> PermissionsViewModel)? = null,
) {
    navigation<OnboardingGraph>(startDestination = Welcome) {
        composable<Welcome> { WelcomeRoute(onContinue = { navController.navigateToSignIn(createAccount = true) }) }
        composable<SignIn> {
            SignInRoute(
                onContinue = { navController.navigateToPermissions() },
                onBack = { navController.popBackStack() },
                viewModel = signInViewModel?.invoke() ?: hiltViewModel(),
            )
        }
        composable<Permissions> {
            PermissionsRoute(
                onFinish = { toast, _ -> onFinished(toast) },
                viewModel =
                    permissionsViewModel?.invoke() ?: hiltViewModel(),
            )
        }
    }
}
