package com.dculus.vesper.core.sync

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/** A launchable app on the child's phone (`devices/{id}/apps/{pkg}`). */
data class DeviceApp(
    val pkg: String,
    val label: String,
)

/** A block the parent made for a child's phone, on or off. */
data class RemoteBlock(
    val rule: KidsRule,
    val enabled: Boolean,
)

/** A lock or unlock command as the Remote screen folds it into "which apps are locked". */
data class LockEvent(
    val id: String,
    val lock: Boolean,
    val pkg: String,
    /** Server time; null while the server has not stamped it yet (then it is the newest). */
    val createdAtMillis: Long?,
    val status: CommandStatus,
)

/**
 * The packages locked by [events]: replayed oldest first, so the last lock or unlock of an app wins. A command that
 * failed or expired never took effect and is skipped; pending and done ones count (the child applies them in order).
 */
fun lockedPackages(events: List<LockEvent>): Set<String> {
    val locked = linkedSetOf<String>()
    events
        .filter { it.status == CommandStatus.PENDING || it.status == CommandStatus.DONE }
        .sortedWith(compareBy<LockEvent> { it.createdAtMillis ?: Long.MAX_VALUE }.thenBy { it.id })
        .forEach { if (it.lock) locked += it.pkg else locked -= it.pkg }
    return locked
}

/**
 * The locked apps as the parent shows them. [reported] is the set the child phone says it enforces (`lockedApps` on
 * the device doc); null means an older Kids build that does not report it, and then the commands alone decide
 * ([lockedPackages]). Otherwise the reported set is the base and only commands still PENDING (not yet applied by
 * the child) are laid over it, oldest first. Done commands are already in the report, and expired or failed ones
 * never took effect.
 */
fun lockedState(
    reported: Set<String>?,
    events: List<LockEvent>,
): Set<String> {
    if (reported == null) return lockedPackages(events)
    val locked = reported.toCollection(linkedSetOf())
    events
        .filter { it.status == CommandStatus.PENDING }
        .sortedWith(compareBy<LockEvent> { it.createdAtMillis ?: Long.MAX_VALUE }.thenBy { it.id })
        .forEach { if (it.lock) locked += it.pkg else locked -= it.pkg }
    return locked
}

/** What the parent's Remote screen reads from, and the two direct writes it makes, for one child phone. */
interface RemoteDeviceRepository {
    /** The child's launchable apps. The flow fails when the listener is denied or lost. */
    fun observeApps(target: DeviceTarget): Flow<List<DeviceApp>>

    /**
     * The newest usage day the phone reported, or null when it has reported none. The child names the day in its own
     * time zone, so the caller decides whether that is "today" for the parent.
     */
    fun observeLatestUsage(target: DeviceTarget): Flow<UsageSummary?>

    /** Every block for this phone, on or off, by name. */
    fun observeBlocks(target: DeviceTarget): Flow<List<RemoteBlock>>

    /** Packages the parent has locked, derived from the lock and unlock commands sent. */
    fun observeLocked(target: DeviceTarget): Flow<Set<String>>

    /** Switches a block on or off. Offline, Firestore keeps the write. Throws when the server refuses it. */
    suspend fun setBlockEnabled(
        target: DeviceTarget,
        blockId: String,
        enabled: Boolean,
    )

    /** Marks a tamper alert as dismissed (the only field the rules let the parent change). */
    suspend fun dismissAlert(
        target: DeviceTarget,
        alertId: String,
    )

    /** Renames the phone (`name` on the device doc, at most [MAX_DEVICE_NAME] characters; the rules enforce it). */
    suspend fun renameDevice(
        target: DeviceTarget,
        name: String,
    )
}

/** The longest phone name the rules accept. */
const val MAX_DEVICE_NAME = 60

/** [name] cut to [MAX_DEVICE_NAME] UTF-16 units; a surrogate pair at the limit is dropped whole, never split. */
fun clipDeviceName(name: String): String {
    if (name.length <= MAX_DEVICE_NAME) return name
    val cut = if (name[MAX_DEVICE_NAME - 1].isHighSurrogate()) MAX_DEVICE_NAME - 1 else MAX_DEVICE_NAME
    return name.take(cut)
}

internal class FirebaseRemoteDeviceRepository(
    private val firestore: FirebaseFirestore,
) : RemoteDeviceRepository {
    private fun device(target: DeviceTarget) =
        firestore
            .collection("users")
            .document(target.parentUid)
            .collection("devices")
            .document(target.deviceId)

    override fun observeApps(target: DeviceTarget): Flow<List<DeviceApp>> =
        callbackFlow {
            val registration =
                device(target).collection("apps").addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                    } else if (snapshot != null) {
                        trySend(
                            snapshot.documents.map {
                                DeviceApp(it.id, it.getString("label")?.takeIf { l -> l.isNotBlank() } ?: it.id)
                            },
                        )
                    }
                }
            awaitClose { registration.remove() }
        }

    override fun observeLatestUsage(target: DeviceTarget): Flow<UsageSummary?> =
        callbackFlow {
            val registration =
                device(target)
                    .collection("usage")
                    .orderBy(FieldPath.documentId(), Query.Direction.DESCENDING)
                    .limit(1)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error)
                        } else if (snapshot != null) {
                            trySend(snapshot.documents.firstOrNull()?.toUsage())
                        }
                    }
            awaitClose { registration.remove() }
        }

    override fun observeBlocks(target: DeviceTarget): Flow<List<RemoteBlock>> =
        callbackFlow {
            val registration =
                device(target).collection("blocks").addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                    } else if (snapshot != null) {
                        val blocks =
                            snapshot.documents.mapNotNull {
                                val data = it.data.orEmpty()
                                parseRuleAnyState(it.id, data)?.let { rule ->
                                    RemoteBlock(rule, data["enabled"] == true)
                                }
                            }
                        trySend(blocks.sortedBy { it.rule.name })
                    }
                }
            awaitClose { registration.remove() }
        }

    override fun observeLocked(target: DeviceTarget): Flow<Set<String>> =
        callbackFlow {
            // Null until the first snapshot of each listener; the pair is combined once both have arrived.
            var reported: Set<String>? = null
            var haveDevice = false
            var events: List<LockEvent>? = null
            val lock = Any()

            fun emit() {
                val current = events
                if (haveDevice && current != null) trySend(lockedState(reported, current))
            }
            val deviceRegistration =
                device(target).addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                    } else if (snapshot != null) {
                        synchronized(lock) {
                            reported = snapshot.reportedLockedApps()
                            haveDevice = true
                            emit()
                        }
                    }
                }
            val commandsRegistration =
                device(target)
                    .collection("commands")
                    .whereIn("type", listOf(CommandType.BLOCK_APP.name, CommandType.UNBLOCK_APP.name))
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error)
                        } else if (snapshot != null) {
                            synchronized(lock) {
                                events = snapshot.documents.mapNotNull { it.toLockEvent() }
                                emit()
                            }
                        }
                    }
            awaitClose {
                deviceRegistration.remove()
                commandsRegistration.remove()
            }
        }

    override suspend fun setBlockEnabled(
        target: DeviceTarget,
        blockId: String,
        enabled: Boolean,
    ) {
        device(target)
            .collection("blocks")
            .document(blockId)
            .update("enabled", enabled)
            .await()
    }

    override suspend fun dismissAlert(
        target: DeviceTarget,
        alertId: String,
    ) {
        device(target)
            .collection("alerts")
            .document(alertId)
            .update("dismissed", true)
            .await()
    }

    override suspend fun renameDevice(
        target: DeviceTarget,
        name: String,
    ) {
        device(target).update("name", clipDeviceName(name.trim())).await()
    }
}

/** The `lockedApps` the child reported, only its strings; null when the field is absent or not a list. */
private fun DocumentSnapshot.reportedLockedApps(): Set<String>? =
    (get("lockedApps") as? List<*>)?.filterIsInstance<String>()?.toSet()

private fun DocumentSnapshot.toLockEvent(): LockEvent? {
    val lock = getString("type")?.let { CommandType.entries.firstOrNull { c -> c.name == it } }
    val pkg = (get("payload") as? Map<*, *>)?.get("pkg") as? String
    val isLockCommand = lock == CommandType.BLOCK_APP || lock == CommandType.UNBLOCK_APP
    return if (!isLockCommand || pkg == null) {
        null
    } else {
        LockEvent(
            id = id,
            lock = lock == CommandType.BLOCK_APP,
            pkg = pkg,
            createdAtMillis =
                getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time,
            status = CommandStatus.fromWire(getString("status")),
        )
    }
}

/** A usage document read defensively: the rules only bound the size of `apps`, not what is in it. */
private fun DocumentSnapshot.toUsage(): UsageSummary {
    val apps =
        (get("apps") as? List<*>).orEmpty().mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            val pkg = m["pkg"] as? String ?: return@mapNotNull null
            UsageAppEntry(
                pkg = pkg,
                label = (m["label"] as? String)?.takeIf { it.isNotBlank() } ?: pkg,
                mins = (m["mins"] as? Number)?.toInt() ?: 0,
                opens = (m["opens"] as? Number)?.toInt() ?: 0,
            )
        }
    return UsageSummary(id, getLong("totalMins")?.toInt() ?: 0, apps)
}

/** Used when the build has no Firebase configuration: no phone is linked, so there is nothing to read or change. */
internal object NoRemoteDeviceRepository : RemoteDeviceRepository {
    override fun observeApps(target: DeviceTarget): Flow<List<DeviceApp>> = flowOf(emptyList())

    override fun observeLatestUsage(target: DeviceTarget): Flow<UsageSummary?> = flowOf(null)

    override fun observeBlocks(target: DeviceTarget): Flow<List<RemoteBlock>> = flowOf(emptyList())

    override fun observeLocked(target: DeviceTarget): Flow<Set<String>> = flowOf(emptySet())

    override suspend fun setBlockEnabled(
        target: DeviceTarget,
        blockId: String,
        enabled: Boolean,
    ) = error("No Firebase configuration")

    override suspend fun dismissAlert(
        target: DeviceTarget,
        alertId: String,
    ) = error("No Firebase configuration")

    override suspend fun renameDevice(
        target: DeviceTarget,
        name: String,
    ) = error("No Firebase configuration")
}

/** In-memory repository for tests: the test sets the flows' values and reads back the writes. */
class FakeRemoteDeviceRepository : RemoteDeviceRepository {
    val apps = MutableStateFlow<List<DeviceApp>>(emptyList())
    val usage = MutableStateFlow<UsageSummary?>(null)
    val blocks = MutableStateFlow<List<RemoteBlock>>(emptyList())
    val locked = MutableStateFlow<Set<String>>(emptySet())

    val blockWrites = mutableListOf<Pair<String, Boolean>>()
    val dismissed = mutableListOf<String>()
    val renames = mutableListOf<String>()

    /** Set to make every write throw (the server refused it). */
    var failing = false

    override fun observeApps(target: DeviceTarget): Flow<List<DeviceApp>> = apps

    override fun observeLatestUsage(target: DeviceTarget): Flow<UsageSummary?> = usage

    override fun observeBlocks(target: DeviceTarget): Flow<List<RemoteBlock>> = blocks

    override fun observeLocked(target: DeviceTarget): Flow<Set<String>> = locked

    override suspend fun setBlockEnabled(
        target: DeviceTarget,
        blockId: String,
        enabled: Boolean,
    ) {
        if (failing) error("refused")
        blockWrites += blockId to enabled
    }

    override suspend fun dismissAlert(
        target: DeviceTarget,
        alertId: String,
    ) {
        if (failing) error("refused")
        dismissed += alertId
    }

    override suspend fun renameDevice(
        target: DeviceTarget,
        name: String,
    ) {
        if (failing) error("refused")
        renames += name
    }
}
