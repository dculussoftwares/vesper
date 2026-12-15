package com.dculus.vesper.core.blocking.permissions

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.dculus.vesper.core.blocking.BlockingLog
import java.util.Locale

/**
 * The "autostart" / "protected apps" screens of the phone makers that stop background apps on their own, and a safe way
 * to open one. Without `QUERY_ALL_PACKAGES` the app cannot ask whether such a screen exists, so [open] just tries each
 * component and falls back to the app's own info screen. Shown only for the makers in [Maker] (see [appliesTo]).
 */
object OemAutostart {
    /** Makers with a known screen. [names] are lower-case `Build.MANUFACTURER` values. */
    internal enum class Maker(
        val names: Set<String>,
        val components: List<ComponentName>,
    ) {
        XIAOMI(
            setOf("xiaomi", "redmi", "poco"),
            listOf(c("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        ),
        OPPO(
            setOf("oppo", "realme"),
            listOf(
                c("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                c("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                c("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ),
        ),
        VIVO(
            setOf("vivo", "iqoo"),
            listOf(
                c("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                c("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ),
        ),
        HUAWEI(
            setOf("huawei", "honor"),
            listOf(
                c("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                c("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ),
        ),
        SAMSUNG(
            setOf("samsung"),
            listOf(c("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")),
        ),
        ONEPLUS(
            setOf("oneplus"),
            listOf(c("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")),
        ),
        ASUS(setOf("asus"), listOf(c("com.asus.mobilemanager", "com.asus.mobilemanager.MainActivity"))),
        TRANSSION(
            setOf("tecno", "infinix", "itel", "transsion"),
            listOf(c("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")),
        ),
        ;

        companion object {
            fun of(manufacturer: String?): Maker? {
                val name = manufacturer?.trim()?.lowercase(Locale.ROOT)
                return entries.firstOrNull { name in it.names }
            }
        }
    }

    private fun c(
        pkg: String,
        cls: String,
    ) = ComponentName(pkg, cls)

    /** Whether [manufacturer] (`Build.MANUFACTURER`) has a known autostart screen. */
    fun appliesTo(manufacturer: String?): Boolean = Maker.of(manufacturer) != null

    /** The screens to try for [manufacturer], most likely first; empty for any other maker. */
    internal fun intentsFor(manufacturer: String?): List<Intent> =
        Maker
            .of(
                manufacturer,
            )?.components
            .orEmpty()
            .map { Intent().setComponent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    /**
     * Opens the maker's autostart screen, trying each known one in turn. [start] throws what `startActivity` throws;
     * the first that does not is used. Returns false when none opened, so the caller shows [PermissionIntents.appInfo].
     */
    internal fun open(
        manufacturer: String?,
        start: (Intent) -> Unit,
    ): Boolean {
        for (intent in intentsFor(manufacturer)) {
            try {
                start(intent)
                return true
            } catch (e: ActivityNotFoundException) {
                BlockingLog.log(
                    "Autostart",
                    "${intent.component?.flattenToShortString()} not found (${e.javaClass.simpleName})",
                )
            } catch (e: SecurityException) {
                BlockingLog.log("Autostart", "${intent.component?.flattenToShortString()} not allowed: ${e.message}")
            }
        }
        return false
    }

    /** Opens the autostart screen of this phone's maker, or this app's info screen when none can be opened. */
    fun openOrAppInfo(
        context: Context,
        manufacturer: String?,
    ) {
        if (open(manufacturer, context::startActivity)) return
        try {
            context.startActivity(PermissionIntents.appInfo(context.packageName))
        } catch (e: ActivityNotFoundException) {
            BlockingLog.log("Autostart", "no app info screen: ${e.message}")
        }
    }
}
