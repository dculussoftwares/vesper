package com.dculus.vesper.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.dculus.vesper.core.navigation.Home

fun NavController.navigateToHome(navOptions: NavOptions? = null) = navigate(Home, navOptions)

private const val OPEN_BREAK_SHEET_KEY = "open_break_sheet"

/**
 * Asks Home, which must be on the back stack, to show the "Take a break" sheet (widget and Quick Settings tile).
 * The caller makes sure no break is running: starting one from the sheet would replace it.
 */
fun NavController.openBreakSheet() {
    getBackStackEntry<Home>().savedStateHandle[OPEN_BREAK_SHEET_KEY] = true
}

/**
 * Home tab. [destinations] says where its buttons lead. [viewModelProvider] supplies the ViewModel; null uses Hilt
 * (lets navigation tests run without a Hilt application).
 */
fun NavGraphBuilder.homeScreen(
    destinations: HomeDestinations,
    viewModelProvider: (@Composable () -> HomeViewModel)? = null,
) {
    composable<Home> { entry ->
        val openSheet by
            entry.savedStateHandle.getStateFlow(OPEN_BREAK_SHEET_KEY, false).collectAsStateWithLifecycle()
        HomeRoute(
            destinations = destinations,
            viewModel = viewModelProvider?.invoke() ?: hiltViewModel(),
            openBreakSheet = openSheet,
            onBreakSheetOpen = { entry.savedStateHandle[OPEN_BREAK_SHEET_KEY] = false },
        )
    }
}
