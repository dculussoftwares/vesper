package com.dculus.vesper.core.blocking.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Telephony
import android.telecom.TelecomManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Own package, launcher(s), dialers and in-call screens, default SMS app, emergency and alarm apps, Settings,
 * System UI and the permission dialogs. These stay open even when a block or lock names them: a person must never
 * miss a call or an alarm, or be unable to get help.
 */
class AndroidBlockAllowlistProvider
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : BlockAllowlistProvider {
        override fun allowlist(): Set<String> =
            buildSet {
                add(context.packageName)
                add(SYSTEM_UI)
                add(SETTINGS)
                addAll(CALLS)
                addAll(EMERGENCY)
                addAll(CLOCKS)
                addAll(PERMISSION_DIALOGS)
                addAll(launchers())
                addAll(systemClocks())
                defaultDialer()?.let(::add)
                systemDialer()?.let(::add)
                defaultSms()?.let(::add)
            }

        // The <queries> intents are declared in this module's manifest.
        @SuppressLint("QueryPermissionsNeeded")
        private fun launchers(): Set<String> {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val pm = context.packageManager
            val default = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            // "android" is the chooser: no default is set, so every launcher counts.
            if (default != null && default != ANDROID) return setOf(default)
            return pm
                .queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNullTo(HashSet()) { it.activityInfo?.packageName }
        }

        /**
         * The phone's own clock, whatever its maker calls it. Preinstalled apps only: any installed app can claim
         * the alarm intents, and that must not be a way to stay unblocked.
         */
        @SuppressLint("QueryPermissionsNeeded") // The <queries> intents are in this module's manifest.
        private fun systemClocks(): Set<String> =
            listOf(AlarmClock.ACTION_SHOW_ALARMS, AlarmClock.ACTION_SET_ALARM)
                .flatMap { context.packageManager.queryIntentActivities(Intent(it), 0) }
                .mapNotNull { it.activityInfo }
                .filter { (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0 }
                .mapTo(HashSet()) { it.packageName }

        private fun defaultDialer(): String? =
            try {
                context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
            } catch (_: SecurityException) {
                null
            }

        /** The preinstalled phone app, which still handles emergency calls when another one is the default. */
        private fun systemDialer(): String? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.getSystemService(TelecomManager::class.java)?.systemDialerPackage
            } else {
                null
            }

        private fun defaultSms(): String? =
            try {
                Telephony.Sms.getDefaultSmsPackage(context)
            } catch (_: SecurityException) {
                null
            }

        private companion object {
            const val SYSTEM_UI = "com.android.systemui"
            const val SETTINGS = "com.android.settings"
            const val ANDROID = "android"

            /** In-call screens and telephony, which makers ship apart from the dialer. */
            val CALLS =
                setOf(
                    "com.android.phone",
                    "com.android.server.telecom",
                    "com.android.incallui",
                    "com.samsung.android.incallui",
                )

            /** AOSP emergency information and alerts, and Google's Personal Safety. */
            val EMERGENCY =
                setOf(
                    "com.android.emergency",
                    "com.google.android.apps.safetyhub",
                    "com.android.cellbroadcastreceiver",
                    "com.android.cellbroadcastreceiver.module",
                    "com.google.android.cellbroadcastreceiver",
                )

            /** Maker clocks, plus the widely used alarm apps that ring with their own full screen. */
            val CLOCKS =
                setOf(
                    "com.google.android.deskclock",
                    "com.android.deskclock",
                    "com.sec.android.app.clockpackage",
                    "com.oneplus.deskclock",
                    "com.coloros.alarmclock",
                    "com.oplus.alarmclock",
                    "com.android.BBKClock",
                    "com.huawei.deskclock",
                    "com.hihonor.deskclock",
                    "com.asus.deskclock",
                    "com.transsion.deskclock",
                    "com.sonyericsson.organizer",
                    "droom.sleepIfUCan",
                    "com.urbandroid.sleep",
                )

            /** A call or an allowed app can ask for a permission; covering the question would leave it stuck. */
            val PERMISSION_DIALOGS =
                setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
        }
    }
