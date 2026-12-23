package com.dculus.vesper.analytics

import android.content.Context
import android.os.Bundle
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * The second destination of the opt-in stats: Google Analytics, through Firebase. [OpenPanelAnalytics] owns the
 * consent and calls this only while it is granted; the manifest keeps the SDK off until [start].
 */
interface GoogleAnalytics {
    /** Turns collection on. The SDK remembers it across app starts. */
    fun start()

    /** Turns collection off, clears what was not sent and forgets Google's app instance id. */
    fun stop()

    fun log(
        event: String,
        properties: Map<String, Any?>,
    )
}

/** Debug builds, and builds without a Firebase configuration. */
object NoGoogleAnalytics : GoogleAnalytics {
    override fun start() = Unit

    override fun stop() = Unit

    override fun log(
        event: String,
        properties: Map<String, Any?>,
    ) = Unit
}

/** Thin glue over the Firebase SDK. What may be sent is decided by [GoogleAnalyticsEvent], which is unit-tested. */
class FirebaseGoogleAnalytics(
    context: Context,
) : GoogleAnalytics {
    private val firebase by lazy { FirebaseAnalytics.getInstance(context) }

    override fun start() = firebase.setAnalyticsCollectionEnabled(true)

    override fun stop() {
        firebase.setAnalyticsCollectionEnabled(false)
        firebase.resetAnalyticsData()
    }

    override fun log(
        event: String,
        properties: Map<String, Any?>,
    ) {
        val params = GoogleAnalyticsEvent.params(event, properties) ?: return
        val bundle = Bundle()
        params.forEach { (key, value) ->
            if (value is Long) bundle.putLong(key, value) else bundle.putString(key, "$value")
        }
        firebase.logEvent(event, bundle)
    }
}

/**
 * Which events and properties go to Google. App names never do: which apps someone uses or blocks stays with us.
 * Crash reports never do either.
 */
object GoogleAnalyticsEvent {
    private const val MAX_VALUE_LENGTH = 100
    private const val SCREEN_NAME = "screen_name"
    private val APP_NAME_EVENTS = setOf(AnalyticsEvents.APP_USAGE_DAILY, AnalyticsEvents.BLOCKED_APP_DAILY)
    private val APP_NAME_PROPS = setOf(Props.PACKAGE, Props.APPS, Props.CATEGORIES)

    /** The parameters to log (Long or String values), or null when the whole event must not be sent. */
    fun params(
        event: String,
        properties: Map<String, Any?>,
    ): Map<String, Any>? {
        if (event in APP_NAME_EVENTS || event == AnalyticsEvents.APP_CRASH) return null
        return buildMap {
            properties.forEach { (key, value) ->
                if (value == null || key in APP_NAME_PROPS) return@forEach
                // Google's own name for the screen, so its Pages and screens report works.
                val name = if (event == AnalyticsEvents.SCREEN_VIEW && key == Props.SCREEN) SCREEN_NAME else key
                put(name, value.toParam())
            }
        }
    }

    private fun Any.toParam(): Any =
        when (this) {
            is Int -> toLong()
            is Long -> this
            is Enum<*> -> name.lowercase()
            else -> toString().take(MAX_VALUE_LENGTH)
        }
}
