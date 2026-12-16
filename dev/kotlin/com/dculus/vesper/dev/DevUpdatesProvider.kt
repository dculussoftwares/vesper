package com.dculus.vesper.dev

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appdistribution.FirebaseAppDistribution

private const val TAG = "DevUpdates"

/**
 * Dev builds only: offers a newer App Distribution build the first time the main screen is shown. A provider so that
 * neither app's code has to know about it.
 */
class DevUpdatesProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val application = context?.applicationContext as? Application ?: return false
        application.registerActivityLifecycleCallbacks(CheckOnce())
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}

private class CheckOnce : Application.ActivityLifecycleCallbacks {
    private var checked = false

    override fun onActivityResumed(activity: Activity) {
        // Only the main screen: never over a block screen. Builds without a Firebase config have nothing to ask.
        if (checked || activity.javaClass.simpleName != "MainActivity") return
        if (FirebaseApp.getApps(activity).isEmpty()) return
        checked = true
        FirebaseAppDistribution
            .getInstance()
            .updateIfNewReleaseAvailable()
            .addOnFailureListener {
                checked = false // e.g. offline: ask again the next time the main screen is shown
                Log.w(TAG, "Update check failed", it)
            }
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
