package com.dculus.vesper.role

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.screen.BlockScreenExtras
import com.dculus.vesper.core.blocking.standard.BlockingService
import com.dculus.vesper.core.blocking.standard.StandardEngineHost
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.blocking.watchdog.WatchdogHost
import com.dculus.vesper.kids.KidsBlockScreenExtras
import com.dculus.vesper.kids.monitoring.MonitoringLauncher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/**
 * Where the standard engine runs: in the monitoring service while this is a child's phone (it keeps the "Managed by"
 * notice up), in [BlockingService] otherwise. Read at every start, so a role switch needs no restart of the app.
 */
class RoleAwareStandardHost
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val roles: RoleStore,
        private val monitoring: MonitoringLauncher,
    ) : StandardEngineHost {
        override fun start() {
            if (roles.isChild) {
                monitoring.sync()
                return
            }
            try {
                ContextCompat.startForegroundService(context, Intent(context, BlockingService::class.java))
            } catch (
                @Suppress("TooGenericExceptionCaught") e: RuntimeException,
            ) {
                // ForegroundServiceStartNotAllowedException (API 31+) is a RuntimeException.
                BlockingLog.log("Host", "could not start the blocking service: ${e.message}")
            }
        }
    }

/**
 * The watchdog restarts whichever engine host is current. A child's phone does not tell the person itself: the parent
 * is alerted by the permission watcher instead.
 */
class RoleAwareWatchdogHost
    @Inject
    constructor(
        private val roles: RoleStore,
        private val starter: StandardEngineStarter,
        private val monitoring: MonitoringLauncher,
    ) : WatchdogHost {
        override val notifiesPerson: Boolean get() = !roles.isChild

        override fun restart() = if (roles.isChild) monitoring.sync() else starter.sync()
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class RoleHostModule {
    @Binds
    abstract fun host(impl: RoleAwareStandardHost): StandardEngineHost

    @Binds
    abstract fun watchdogHost(impl: RoleAwareWatchdogHost): WatchdogHost

    /** Shows "ask for more time" under the block screen only while a parent is linked, which only a child phone is. */
    @Binds
    abstract fun extras(impl: KidsBlockScreenExtras): BlockScreenExtras
}
