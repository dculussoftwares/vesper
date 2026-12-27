package com.dculus.vesper.core.update

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import timber.log.Timber

/**
 * The oldest version that may still be used: `appConfig/{applicationId}.minVersionCode`, set by Terraform
 * (`infra/gcp`, `min_version_codes`). Firestore's cache answers when offline. Nothing is reported without Firebase,
 * without the document, or on an error.
 */
internal class MinimumVersionSource(
    private val context: Context,
) {
    private var registration: ListenerRegistration? = null

    fun start(onMinimum: (Long?) -> Unit) {
        if (registration != null || FirebaseApp.getApps(context).isEmpty()) return
        registration =
            FirebaseFirestore
                .getInstance()
                .collection("appConfig")
                .document(context.packageName)
                .addSnapshotListener { document, error ->
                    if (error != null) {
                        Timber.d(error, "Minimum version check failed")
                    } else {
                        onMinimum(document?.getLong("minVersionCode"))
                    }
                }
    }

    fun stop() {
        registration?.remove()
        registration = null
    }
}
