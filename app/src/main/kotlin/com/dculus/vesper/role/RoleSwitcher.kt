package com.dculus.vesper.role

import android.content.Context
import android.content.Intent
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import com.dculus.vesper.core.blocking.standard.BlockingService
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.kids.monitoring.MonitoringLauncher
import com.dculus.vesper.kids.monitoring.ParentLinkStore
import com.dculus.vesper.kids.monitoring.RulesCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Changes what this phone is for. The two sides share one Firebase session, one database of blocks and one engine, so
 * a switch hands each of them over cleanly instead of letting the two mix:
 *
 * - **To a child's phone:** the parent account signs out (the child's anonymous identity takes the session), the blocks
 *   made here are cleared (a parent's rules replace them once linked), the standby service gives way to the
 *   monitoring service, and anonymous stats are switched off.
 * - **Back to a parent's phone:** only once the child link is gone. A linked phone must be unlinked first, so a child
 *   cannot leave their parent's rules by changing the role.
 *
 * Either way the setup flag is cleared, so the new side runs its own permission setup.
 */
@Singleton
class RoleSwitcher
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val roles: RoleStore,
        private val auth: AuthRepository,
        private val settings: SettingsRepository,
        private val consent: AnalyticsConsentController,
        private val rules: RulesCleaner,
        private val links: ParentLinkStore,
        private val monitoring: MonitoringLauncher,
        private val standardEngine: StandardEngineStarter,
    ) {
        /** Makes this a parent's phone without changing anything else (the first start, or an older install). */
        fun confirmParent() {
            if (roles.current == null) roles.set(AppRole.PARENT)
        }

        suspend fun useAsChildPhone() {
            if (roles.current == AppRole.CHILD) return
            // Before the role changes, while the answer can still be sent: someone who shared stats stops sharing.
            if (consent.consent.first() == AnalyticsConsent.GRANTED) consent.decline()
            // The anonymous session of an earlier child stint is not an account and stays (the child keeps one id).
            if (auth.currentUser.first() != null) auth.signOut()
            rules.clear()
            context.stopService(Intent(context, BlockingService::class.java))
            settings.setOnboardingComplete(false)
            roles.set(AppRole.CHILD)
            monitoring.sync()
        }

        /** False, with nothing changed, while this phone is still linked to a parent (unlink it first). */
        suspend fun useAsParentPhone(): Boolean {
            val allowed = roles.current != AppRole.CHILD || links.parentName == null
            if (allowed && roles.current == AppRole.CHILD) {
                settings.setOnboardingComplete(false)
                roles.set(AppRole.PARENT)
                monitoring.sync()
                standardEngine.sync()
            }
            return allowed
        }
    }
