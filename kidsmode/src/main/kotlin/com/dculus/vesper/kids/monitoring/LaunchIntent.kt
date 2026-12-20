package com.dculus.vesper.kids.monitoring

import android.content.Context
import android.content.Intent

/**
 * Opens whichever app hosts the child-phone code: Vesper Kids, or Vesper in its "Child phone" mode. The launcher
 * activity differs, so the notifications ask the package manager instead of naming one.
 */
internal fun Context.openAppIntent(): Intent =
    packageManager.getLaunchIntentForPackage(packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(packageName)
