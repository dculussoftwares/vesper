package com.dculus.vesper.navigation

import android.content.Intent
import com.dculus.vesper.push.PushNotifier

private val DEVICE_ID = Regex("^[A-Za-z0-9_-]{1,128}$")

/** The linked phone a tapped push is about, or null. The launcher activity is exported, so the id is checked. */
internal fun Intent?.deviceToOpen(): String? =
    this?.getStringExtra(PushNotifier.EXTRA_OPEN_DEVICE)?.takeIf(DEVICE_ID::matches)
