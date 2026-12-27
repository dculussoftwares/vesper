package com.dculus.vesper.kids

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dculus.vesper.core.navigation.KidsHome
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.update.InAppUpdateController
import com.dculus.vesper.core.update.UpdateGate
import com.dculus.vesper.core.update.UpdatePrompt
import com.dculus.vesper.kids.monitoring.MonitoringLauncher
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val start: KidsStartViewModel by viewModels()

    @Inject
    lateinit var monitoringLauncher: MonitoringLauncher

    // Created in onCreate: a field initializer would run before the activity has a context.
    private lateinit var updates: InAppUpdateController

    override fun onStart() {
        super.onStart()
        // A foreground start is always allowed from a visible activity: recovers a start refused at process launch
        // and picks up notifications being turned back on.
        monitoringLauncher.sync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        updates = InAppUpdateController(this)
        setContent {
            VesperTheme {
                UpdateGate(updates) {
                    start.startRoute
                        .collectAsState()
                        .value
                        ?.let {
                            val navController = rememberNavController()
                            KidsNavigation(
                                startRoute = it,
                                onSetupComplete = start::completeSetup,
                                navController = navController,
                            )
                            // Not over first-run setup (permissions, link, consent): only while Home is showing.
                            val onHome =
                                navController
                                    .currentBackStackEntryAsState()
                                    .value
                                    ?.destination
                                    ?.hasRoute<KidsHome>()
                            if (onHome == true) UpdatePrompt(updates)
                        }
                }
            }
        }
    }
}
