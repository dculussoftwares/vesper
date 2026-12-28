package com.dculus.vesper.core.usage

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.core.content.ContextCompat
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.appCategory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.text.Collator
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Packages of the Vesper apps themselves; never offered for blocking. */
internal val OwnPackages: Set<String> =
    setOf("com.dculus.vesper", "com.dculus.vesper.kids", "com.dculus.vesper.dev", "com.dculus.vesper.kids.dev")

@Singleton
class PackageManagerInstalledAppsRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : InstalledAppsRepository {
        override fun observeLaunchableApps(): Flow<List<AppInfo>> =
            callbackFlow {
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            context: Context?,
                            intent: Intent?,
                        ) {
                            trySend(Unit)
                        }
                    }
                val filter =
                    IntentFilter().apply {
                        addAction(Intent.ACTION_PACKAGE_ADDED)
                        addAction(Intent.ACTION_PACKAGE_REMOVED)
                        addAction(Intent.ACTION_PACKAGE_CHANGED)
                        addDataScheme("package")
                    }
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                trySend(Unit)
                awaitClose { context.unregisterReceiver(receiver) }
            }.conflate()
                .map { queryLaunchableApps() }
                .flowOn(Dispatchers.IO)

        // The <queries> intents are declared in this module's manifest.
        @SuppressLint("QueryPermissionsNeeded")
        private fun queryLaunchableApps(): List<AppInfo> {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved: List<ResolveInfo> =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, 0)
                }
            // Home screens are never part of a category, whatever they declare.
            val homes =
                pm
                    .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    .mapNotNullTo(HashSet()) { it.activityInfo?.packageName }
            val categories =
                resolved.associate {
                    val pkg = it.activityInfo.packageName
                    pkg to appCategory(pkg, it.activityInfo.applicationInfo?.declaredCategory())
                }
            return toSortedApps(
                entries = resolved.map { it.activityInfo.packageName to it.loadLabel(pm).toString() },
                excluded = OwnPackages,
            ).map { app ->
                if (app.pkg in homes) app else app.copy(category = categories[app.pkg])
            }
        }
    }

/** What an app says it is (Android 8+), or the older "is a game" flag. */
internal fun ApplicationInfo.declaredCategory(): AppCategory? =
    when {
        category == ApplicationInfo.CATEGORY_GAME -> AppCategory.GAMES

        category == ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.SOCIAL

        category == ApplicationInfo.CATEGORY_VIDEO -> AppCategory.VIDEO

        @Suppress("DEPRECATION")
        (flags and ApplicationInfo.FLAG_IS_GAME != 0)
        -> AppCategory.GAMES

        else -> null
    }

/** Dedupes by package, drops [excluded] packages and sorts by label using the locale's collation. */
internal fun toSortedApps(
    entries: List<Pair<String, String>>,
    excluded: Set<String>,
    locale: Locale = Locale.getDefault(),
): List<AppInfo> {
    val collator = Collator.getInstance(locale)
    return entries
        .asSequence()
        .filter { (pkg, _) -> pkg !in excluded }
        .distinctBy { (pkg, _) -> pkg }
        .map { (pkg, label) -> AppInfo(pkg, label.ifBlank { pkg }) }
        .sortedWith { a, b ->
            collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.pkg.compareTo(b.pkg)
        }.toList()
}
