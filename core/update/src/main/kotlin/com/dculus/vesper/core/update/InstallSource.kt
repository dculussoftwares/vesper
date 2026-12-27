package com.dculus.vesper.core.update

import android.content.Context
import android.os.Build

private const val PLAY_STORE = "com.android.vending"

/** Whether Google Play installed this app. A sideload signed with the same key can still be offered Play's update. */
internal fun Context.isInstalledFromPlay(): Boolean =
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstallerPackageName(packageName)
        }
    }.getOrNull() == PLAY_STORE
