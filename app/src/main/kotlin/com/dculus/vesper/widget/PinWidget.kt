package com.dculus.vesper.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Asks the launcher to add the widget, or null when it cannot do that. */
internal fun pinWidgetAction(context: Context): (() -> Unit)? {
    val manager = context.getSystemService(AppWidgetManager::class.java)
    if (manager?.isRequestPinAppWidgetSupported != true) return null
    val provider = ComponentName(context, VesperWidgetReceiver::class.java)
    return { manager.requestPinAppWidget(provider, null, null) }
}

@Composable
internal fun rememberPinWidgetAction(): (() -> Unit)? {
    val context = LocalContext.current
    return remember(context) { pinWidgetAction(context) }
}
