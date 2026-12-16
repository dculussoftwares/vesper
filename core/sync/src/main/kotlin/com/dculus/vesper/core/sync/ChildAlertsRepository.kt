package com.dculus.vesper.core.sync

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/** The permissions a Kids phone reports as lost, by their wire name in `alerts/{id}.permission`. */
object AlertPermission {
    const val ACCESSIBILITY = "accessibility"
    const val USAGE = "usage"
    const val OVERLAY = "overlay"
    const val NOTIFICATIONS = "notifications"
}

/** The Kids side of tamper alerts: `devices/{id}/alerts`, which `firestore.rules` let only this phone create. */
interface ChildAlertsRepository {
    /**
     * Opens a `permission_lost` alert for [permission]. With [newLoss] false (the phone only found the permission off,
     * for instance after a restart) it does nothing while an alert for it is still open, so a permission that stays off
     * costs the parent one alert. With [newLoss] true (the phone saw it granted and then lost) it always opens one, so
     * a second loss before the parent dismissed the first one is announced again. Throws on failure.
     */
    suspend fun raisePermissionLost(
        target: DeviceTarget,
        permission: String,
        newLoss: Boolean,
    )

    /** Marks every unresolved alert for [permissions] as resolved: they are switched on again. Throws on failure. */
    suspend fun resolve(
        target: DeviceTarget,
        permissions: Set<String>,
    )
}

internal class FirebaseChildAlertsRepository(
    private val firestore: FirebaseFirestore,
) : ChildAlertsRepository {
    override suspend fun raisePermissionLost(
        target: DeviceTarget,
        permission: String,
        newLoss: Boolean,
    ) {
        val alerts =
            firestore
                .collection("users")
                .document(target.parentUid)
                .collection("devices")
                .document(target.deviceId)
                .collection("alerts")
        if (!newLoss) {
            val open =
                alerts
                    .whereEqualTo("kind", KIND_PERMISSION_LOST)
                    .whereEqualTo("permission", permission)
                    .whereEqualTo("dismissed", false)
                    .get()
                    .await()
            // One that was resolved since does not count: this is a new loss.
            if (open.documents.any { it.getBoolean("resolved") != true }) return
        }
        alerts
            .add(
                mapOf(
                    "kind" to KIND_PERMISSION_LOST,
                    "permission" to permission,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "dismissed" to false,
                    "resolved" to false,
                ),
            ).await()
    }

    override suspend fun resolve(
        target: DeviceTarget,
        permissions: Set<String>,
    ) {
        val open =
            firestore
                .collection("users")
                .document(target.parentUid)
                .collection("devices")
                .document(target.deviceId)
                .collection("alerts")
                .whereEqualTo("resolved", false)
                .get()
                .await()
                .documents
                .filter { it.getString("permission") in permissions }
        if (open.isEmpty()) return
        val batch = firestore.batch()
        open.forEach {
            batch.update(it.reference, mapOf("resolved" to true, "resolvedAt" to FieldValue.serverTimestamp()))
        }
        batch.commit().await()
    }

    private companion object {
        const val KIND_PERMISSION_LOST = "permission_lost"
    }
}

/** Used when the build has no Firebase configuration: nobody is told. */
internal object NoChildAlertsRepository : ChildAlertsRepository {
    override suspend fun raisePermissionLost(
        target: DeviceTarget,
        permission: String,
        newLoss: Boolean,
    ) = Unit

    override suspend fun resolve(
        target: DeviceTarget,
        permissions: Set<String>,
    ) = Unit
}

/** In-memory repository for tests that mirrors the alert rules. */
class FakeChildAlertsRepository : ChildAlertsRepository {
    /** Permissions with an open alert, in the order they were raised. */
    val open = mutableListOf<String>()

    /** Every call, including the ones that found an alert already open. */
    val calls = mutableListOf<String>()

    /** Set to make every write throw (simulates offline). */
    var failing = false

    override suspend fun raisePermissionLost(
        target: DeviceTarget,
        permission: String,
        newLoss: Boolean,
    ) {
        calls += permission
        if (failing) error("offline")
        if (newLoss || permission !in open) open += permission
    }

    /** Every permission set passed to [resolve]. */
    val resolved = mutableListOf<Set<String>>()

    override suspend fun resolve(
        target: DeviceTarget,
        permissions: Set<String>,
    ) {
        if (failing) error("offline")
        // [open] keeps counting what was raised; tests read [resolved] for what was closed.
        resolved += permissions
    }

    /** The parent dismissed every alert for [permission]. */
    fun dismiss(permission: String) {
        open.removeAll { it == permission }
    }
}
