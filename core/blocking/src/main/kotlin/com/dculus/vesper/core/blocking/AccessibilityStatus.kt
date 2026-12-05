package com.dculus.vesper.core.blocking

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

object AccessibilityStatus {
    /** Whether the user has enabled [ForegroundAppService] in Settings. */
    fun isEnabled(context: Context): Boolean {
        val resolver = context.contentResolver
        val self = ComponentName(context, ForegroundAppService::class.java)
        return isEnabled(
            masterSwitchOn = Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1,
            enabledServices = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            self.flattenToString(),
            self.flattenToShortString(),
        )
    }

    /** Pure decision: the system master switch must be on and the service must be in the enabled list. */
    internal fun isEnabled(
        masterSwitchOn: Boolean,
        enabledServices: String?,
        vararg names: String,
    ): Boolean {
        if (!masterSwitchOn || enabledServices.isNullOrEmpty()) return false
        return enabledServices.split(':').any { entry -> names.any { it.equals(entry, ignoreCase = true) } }
    }

    /**
     * Whether the system has [ForegroundAppService] bound. [isEnabled] only reads the setting, which stays on after
     * the process was killed (Android does not rebind such a service); the manager lists the bound ones. When the
     * manager or the call fails the answer is "running", so a failed read never raises a false alarm.
     */
    fun isRunning(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return true
        val self = ComponentName(context, ForegroundAppService::class.java)
        return try {
            val bound =
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).mapNotNull {
                    it.resolveInfo?.serviceInfo?.let { info -> ComponentName(info.packageName, info.name) }
                }
            isRunning(bound.map { it.flattenToString() }, self.flattenToString())
        } catch (
            @Suppress("TooGenericExceptionCaught") e: RuntimeException,
        ) {
            BlockingLog.log("Accessibility", "could not list bound services: ${e.message}")
            true
        }
    }

    /** Pure decision: no list (the read failed) counts as running; otherwise [self] must be in it. */
    internal fun isRunning(
        boundServices: List<String>?,
        self: String,
    ): Boolean = boundServices == null || boundServices.any { it.equals(self, ignoreCase = true) }
}
