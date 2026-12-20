package com.dculus.vesper.kids

import com.dculus.vesper.core.blocking.screen.BlockScreenExtras
import com.dculus.vesper.core.blocking.standard.StandardEngineHost
import com.dculus.vesper.core.blocking.watchdog.WatchdogHost
import com.dculus.vesper.kids.monitoring.KidsWatchdogHost
import com.dculus.vesper.kids.monitoring.MonitoringStandardHost
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * In the Kids app the monitoring service always hosts the standard engine, and every block screen offers "ask for more
 * time". (The phone app binds role-aware versions of these instead.)
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class KidsHostModule {
    @Binds
    abstract fun host(impl: MonitoringStandardHost): StandardEngineHost

    @Binds
    abstract fun watchdogHost(impl: KidsWatchdogHost): WatchdogHost

    @Binds
    abstract fun extras(impl: KidsBlockScreenExtras): BlockScreenExtras
}
