package com.dculus.vesper.core.sync

import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FAMILY_VERSION
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.MAX_BONUS_MINS
import com.dculus.vesper.core.model.MAX_DAILY_LIMIT_MINS
import com.dculus.vesper.core.model.MIN_DAILY_LIMIT_MINS
import com.dculus.vesper.core.model.TimeRange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/** Extra time the parent gave, read back from the `BONUS_TIME` commands. */
data class BonusEvent(
    val mins: Int,
    /** Null: on today's daily limit; else on that app. */
    val pkg: String?,
    /** Server time; null while the server has not stamped it yet (then it is now). */
    val createdAt: Instant?,
    val status: CommandStatus,
)

/**
 * The daily limit and bedtime of one child phone (`devices/{id}/settings/limits`). The parent writes it, the Kids
 * phone reads it and keeps its own copy.
 */
interface FamilyLimitsRepository {
    /**
     * The limits on each change. Nothing is emitted until they are really known: a missing document in the local
     * cache means "not read yet", never "no limits". Fails when the listener is denied or lost.
     */
    fun observeLimits(target: DeviceTarget): Flow<FamilyLimits>

    /**
     * Parent: sets or (null) removes the daily limit, leaving bedtime alone. Suspends until the server has it, which
     * is never while offline (the write stays queued): the caller decides how long to wait. Throws when refused.
     */
    suspend fun setDailyLimit(
        target: DeviceTarget,
        mins: Int?,
    )

    /** Parent: sets or (null) removes bedtime, leaving the daily limit alone. Otherwise like [setDailyLimit]. */
    suspend fun setBedtime(
        target: DeviceTarget,
        bedtime: Bedtime?,
    )

    /** Parent: the extra time given to this phone, from its commands. */
    fun observeBonuses(target: DeviceTarget): Flow<List<BonusEvent>>

    /** Kids: says on the device doc that this build enforces the limits. Queued, not awaited. */
    fun reportSupport(target: DeviceTarget)
}

private const val FIELD_DAILY = "dailyMins"
private const val FIELD_BEDTIME = "bedtime"
private const val FIELD_UPDATED = "updatedAt"
private const val FIELD_VERSION = "familyVersion"
private const val ALL_DAYS_MASK = 0b1111111

private val WIRE_TIME: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

/** The stored form of [bedtime], as `firestore.rules` require it. */
internal fun bedtimeWire(bedtime: Bedtime): Map<String, Any> =
    mapOf(
        "start" to WIRE_TIME.format(bedtime.range.start),
        "end" to WIRE_TIME.format(bedtime.range.end),
        "days" to bedtime.days.mask,
    )

/** Reads a limits document defensively: a missing or unreadable part is off, the other one still counts. */
internal fun parseFamilyLimits(data: Map<String, Any?>): FamilyLimits =
    FamilyLimits(
        dailyMins = wholeIn(data[FIELD_DAILY], MIN_DAILY_LIMIT_MINS, MAX_DAILY_LIMIT_MINS),
        bedtime = parseBedtime(data[FIELD_BEDTIME] as? Map<*, *>),
    )

private fun parseBedtime(map: Map<*, *>?): Bedtime? {
    val start = wireTime(map?.get("start"))
    val end = wireTime(map?.get("end"))
    val days = wholeIn(map?.get("days"), 1, ALL_DAYS_MASK)
    val range = if (start != null && end != null && start != end) TimeRange(start, end) else null
    return if (range != null && days != null) Bedtime(range, DaysOfWeek(days)) else null
}

private fun wireTime(value: Any?): LocalTime? =
    (value as? String)?.let {
        try {
            LocalTime.parse(it, WIRE_TIME)
        } catch (e: DateTimeParseException) {
            Timber.w(e, "Unreadable bedtime bound")
            null
        }
    }

private fun wholeIn(
    value: Any?,
    lo: Int,
    hi: Int,
): Int? {
    val number = (value as? Number)?.toDouble() ?: return null
    return number.takeIf { it % 1.0 == 0.0 && it >= lo && it <= hi }?.toInt()
}

internal fun bonusFrom(
    payload: Map<*, *>?,
    createdAt: Instant?,
    status: CommandStatus,
): BonusEvent? {
    val mins = wholeIn(payload?.get("mins"), 1, MAX_BONUS_MINS) ?: return null
    return BonusEvent(mins, payload?.get("pkg") as? String, createdAt, status)
}

internal class FirebaseFamilyLimitsRepository(
    private val firestore: FirebaseFirestore,
) : FamilyLimitsRepository {
    private fun device(target: DeviceTarget) =
        firestore
            .collection("users")
            .document(target.parentUid)
            .collection("devices")
            .document(target.deviceId)

    private fun limits(target: DeviceTarget) = device(target).collection("settings").document("limits")

    override fun observeLimits(target: DeviceTarget): Flow<FamilyLimits> =
        callbackFlow {
            val registration =
                // Metadata changes too: the server saying "none" must arrive even when the cache said the same.
                limits(target).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        close(error)
                    } else if (snapshot != null && (snapshot.exists() || !snapshot.metadata.isFromCache)) {
                        trySend(parseFamilyLimits(snapshot.data.orEmpty()))
                    }
                }
            awaitClose { registration.remove() }
        }.distinctUntilChanged()

    override suspend fun setDailyLimit(
        target: DeviceTarget,
        mins: Int?,
    ) = write(target, FIELD_DAILY, mins)

    override suspend fun setBedtime(
        target: DeviceTarget,
        bedtime: Bedtime?,
    ) = write(target, FIELD_BEDTIME, bedtime?.let(::bedtimeWire))

    private suspend fun write(
        target: DeviceTarget,
        field: String,
        value: Any?,
    ) {
        limits(target)
            .set(
                mapOf(field to (value ?: FieldValue.delete()), FIELD_UPDATED to FieldValue.serverTimestamp()),
                SetOptions.mergeFields(field, FIELD_UPDATED),
            ).await()
    }

    override fun observeBonuses(target: DeviceTarget): Flow<List<BonusEvent>> =
        callbackFlow {
            val registration =
                device(target)
                    .collection("commands")
                    .whereEqualTo("type", CommandType.BONUS_TIME.name)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error)
                        } else if (snapshot != null) {
                            trySend(snapshot.documents.mapNotNull { it.toBonus() })
                        }
                    }
            awaitClose { registration.remove() }
        }

    private fun DocumentSnapshot.toBonus(): BonusEvent? =
        bonusFrom(
            get("payload") as? Map<*, *>,
            getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.toInstant(),
            CommandStatus.fromWire(getString("status")),
        )

    override fun reportSupport(target: DeviceTarget) {
        // Apart from the status heartbeat: a refusal (rules not yet released) must not stop the status writes.
        device(target)
            .update(FIELD_VERSION, FAMILY_VERSION)
            .addOnFailureListener { Timber.w(it, "Reporting family support was rejected") }
    }
}

/** Used when the build has no Firebase configuration: nothing is sent and nothing arrives. */
internal object NoFamilyLimitsRepository : FamilyLimitsRepository {
    override fun observeLimits(target: DeviceTarget): Flow<FamilyLimits> = emptyFlow()

    override suspend fun setDailyLimit(
        target: DeviceTarget,
        mins: Int?,
    ) = error("No Firebase configuration")

    override suspend fun setBedtime(
        target: DeviceTarget,
        bedtime: Bedtime?,
    ) = error("No Firebase configuration")

    override fun observeBonuses(target: DeviceTarget): Flow<List<BonusEvent>> = flowOf(emptyList())

    override fun reportSupport(target: DeviceTarget) = Unit
}

/** In-memory repository for tests. */
class FakeFamilyLimitsRepository : FamilyLimitsRepository {
    /** Null: not read yet. */
    val limits = MutableStateFlow<FamilyLimits?>(FamilyLimits())
    val bonuses = MutableStateFlow<List<BonusEvent>>(emptyList())
    val dailyWrites = mutableListOf<Int?>()
    val bedtimeWrites = mutableListOf<Bedtime?>()
    var supportReports = 0

    /** Set to make every write throw (the server refused it). */
    var failing = false

    /** Set to make every write wait for ever (the parent is offline). */
    var offline = false

    override fun observeLimits(target: DeviceTarget): Flow<FamilyLimits> =
        kotlinx.coroutines.flow.flow {
            limits.collect { if (it != null) emit(it) }
        }

    override suspend fun setDailyLimit(
        target: DeviceTarget,
        mins: Int?,
    ) {
        check(!failing) { "refused" }
        dailyWrites += mins
        limits.value = (limits.value ?: FamilyLimits()).copy(dailyMins = mins)
        if (offline) kotlinx.coroutines.awaitCancellation()
    }

    override suspend fun setBedtime(
        target: DeviceTarget,
        bedtime: Bedtime?,
    ) {
        check(!failing) { "refused" }
        bedtimeWrites += bedtime
        limits.value = (limits.value ?: FamilyLimits()).copy(bedtime = bedtime)
        if (offline) kotlinx.coroutines.awaitCancellation()
    }

    override fun observeBonuses(target: DeviceTarget): Flow<List<BonusEvent>> = bonuses

    override fun reportSupport(target: DeviceTarget) {
        supportReports++
    }
}
