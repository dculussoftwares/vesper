package com.dculus.vesper

import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.blocking.watchdog.WatchdogHost
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** The phone app's watchdog restart: bring the standby service back (a start the system refuses is only logged). */
class PhoneWatchdogHost
    @Inject
    constructor(
        private val starter: StandardEngineStarter,
    ) : WatchdogHost {
        override val notifiesPerson: Boolean = true

        override fun restart() = starter.sync()
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class WatchdogHostModule {
    @Binds
    abstract fun host(impl: PhoneWatchdogHost): WatchdogHost
}
