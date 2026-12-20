package com.dculus.vesper.feature.onboarding

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.dculus.vesper.core.navigation.OnboardingGraph
import com.dculus.vesper.core.navigation.Permissions
import com.dculus.vesper.core.navigation.SignIn
import com.dculus.vesper.core.navigation.Welcome

fun NavController.navigateToOnboarding(navOptions: NavOptions? = null) = navigate(OnboardingGraph, navOptions)

fun NavController.navigateToSignIn(
    createAccount: Boolean = false,
    navOptions: NavOptions? = null,
) = navigate(SignIn(createAccount), navOptions)

fun NavController.navigateToPermissions(navOptions: NavOptions? = null) = navigate(Permissions, navOptions)

/**
 * The onboarding graph: Welcome, SignIn, Permissions. [onFinished] runs after the last step with the toast to show
 * on the next screen ("All set, {name}" when all four permissions are on). The view-model parameters are null to
 * use Hilt (navigation tests run without it). [onUseAsChildPhone] is set by an app that can run as a child's phone:
 * Welcome then offers it in place of the Kids app's Google Play listing.
 */
fun NavGraphBuilder.onboardingGraph(
    navController: NavController,
    onFinished: (toast: String) -> Unit,
    signInViewModel: (@Composable () -> SignInViewModel)? = null,
    permissionsViewModel: (@Composable () -> PermissionsViewModel)? = null,
    onUseAsChildPhone: (() -> Unit)? = null,
) {
    navigation<OnboardingGraph>(startDestination = Welcome) {
        composable<Welcome> {
            WelcomeRoute(
                onContinue = { navController.navigateToSignIn(createAccount = true) },
                onUseAsChildPhone = onUseAsChildPhone,
            )
        }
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
