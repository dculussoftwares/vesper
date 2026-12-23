package com.dculus.vesper.core.blocking.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.provider.AlarmClock
import android.telecom.TelecomManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidBlockAllowlistProviderTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun home(pkg: String) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = pkg } }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, info)
    }

    private fun alarmApp(
        pkg: String,
        action: String,
        system: Boolean,
    ) {
        val app =
            ApplicationInfo().apply {
                packageName = pkg
                if (system) flags = ApplicationInfo.FLAG_SYSTEM
            }
        val info =
            ResolveInfo().apply {
                activityInfo =
                    ActivityInfo().apply {
                        packageName = pkg
                        applicationInfo = app
                    }
            }
        shadowOf(context.packageManager).addResolveInfoForIntent(Intent(action), info)
    }

    @Test fun containsInCallScreensTelephonyEmergencyAndPermissionDialogs() {
        val list = AndroidBlockAllowlistProvider(context).allowlist()
        listOf(
            "com.samsung.android.incallui",
            "com.android.incallui",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
            "com.google.android.permissioncontroller",
        ).forEach { assertTrue(it in list, it) }
    }

    @Test fun containsWellKnownClocks() {
        val list = AndroidBlockAllowlistProvider(context).allowlist()
        assertTrue("com.sec.android.app.clockpackage" in list)
        assertTrue("com.google.android.deskclock" in list)
    }

    @Test fun containsAPreinstalledClockFoundByItsAlarmIntents() {
        alarmApp("com.maker.clock", AlarmClock.ACTION_SHOW_ALARMS, system = true)
        alarmApp("com.maker.timer", AlarmClock.ACTION_SET_ALARM, system = true)
        val list = AndroidBlockAllowlistProvider(context).allowlist()
        assertTrue("com.maker.clock" in list)
        assertTrue("com.maker.timer" in list)
    }

    @Test fun anInstalledAppCannotExemptItselfByClaimingTheAlarmIntents() {
        alarmApp("com.some.game", AlarmClock.ACTION_SHOW_ALARMS, system = false)
        assertFalse("com.some.game" in AndroidBlockAllowlistProvider(context).allowlist())
    }

    @Test fun containsSystemEssentialsAndOwnPackage() {
        val list = AndroidBlockAllowlistProvider(context).allowlist()
        assertTrue(context.packageName in list)
        assertTrue("com.android.systemui" in list)
        assertTrue("com.android.settings" in list)
    }

    @Test fun containsLauncher() {
        home("com.my.launcher")
        assertTrue("com.my.launcher" in AndroidBlockAllowlistProvider(context).allowlist())
    }

    @Test fun containsDefaultDialer() {
        shadowOf(context.getSystemService(TelecomManager::class.java)).setDefaultDialer("com.my.dialer")
        assertTrue("com.my.dialer" in AndroidBlockAllowlistProvider(context).allowlist())
    }
}
