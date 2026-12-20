package com.dculus.vesper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dculus.vesper.core.navigation.KidsHome
import com.dculus.vesper.core.update.InAppUpdateController
import com.dculus.vesper.core.update.UpdatePrompt
import com.dculus.vesper.kids.KidsNavigation
import com.dculus.vesper.kids.KidsStartViewModel
import java.util.UUID

/**
 * The child-phone side of the app: the same screens as Vesper Kids (permissions, link, consent, home). The start
 * route is read once per stay in this mode (the key), so a later switch back and forth starts from fresh state.
 */
@Composable
internal fun ChildPhone(
    updates: InAppUpdateController,
    onUseAsParentPhone: () -> Unit,
    key: String = rememberSaveable { UUID.randomUUID().toString() },
    start: KidsStartViewModel = hiltViewModel(key = key),
) {
    start.startRoute
        .collectAsState()
        .value
        ?.let { route ->
            val navController = rememberNavController()
            KidsNavigation(
                startRoute = route,
                onSetupComplete = start::completeSetup,
                navController = navController,
                onUseAsParentPhone = onUseAsParentPhone,
            )
            val onHome =
                navController
                    .currentBackStackEntryAsState()
                    .value
                    ?.destination
                    ?.hasRoute<KidsHome>()
            if (onHome == true) UpdatePrompt(updates)
        }
}
