package com.dculus.vesper.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Target value for blocks on this phone; anything else is a linked child's deviceId. */
const val TARGET_ME = "me"

@Entity(tableName = "blocks", indices = [Index("target")])
data class BlockEntity(
    @PrimaryKey val id: String,
    /** [TARGET_ME] or a deviceId. */
    val target: String,
    val type: BlockType,
    val name: String,
    val limitMins: Int?,
    val period: LimitPeriod?,
    val useMins: Int?,
    val restMins: Int?,
    val rangeStart: LocalTime?,
    val rangeEnd: LocalTime?,
    val durationMins: Int?,
    val startedAt: Instant?,
    val days: DaysOfWeek,
    val enabled: Boolean,
    val createdAt: Instant,
    val source: BlockSource,
    @ColumnInfo(defaultValue = "PER_APP") val cycleScope: CycleScope = CycleScope.PER_APP,
    @ColumnInfo(defaultValue = "OFF") val strictness: Strictness = Strictness.OFF,
    /** Seconds of a "pause before opening" block; null for every other type. */
    val pauseSecs: Int? = null,
    /** The app categories the block covers. */
    @ColumnInfo(defaultValue = "") val categories: Set<AppCategory> = emptySet(),
)

@Entity(
    tableName = "block_apps",
    primaryKeys = ["blockId", "pkg"],
    foreignKeys = [
        ForeignKey(
            entity = BlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["blockId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("pkg")],
)
data class BlockAppEntity(
    val blockId: String,
    val pkg: String,
)

@Entity(tableName = "locked_apps", primaryKeys = ["pkg", "target"], indices = [Index("target")])
data class LockedAppEntity(
    val pkg: String,
    val target: String,
    val since: Instant,
)

@Entity(
    tableName = "cycle_state",
    primaryKeys = ["blockId", "pkg"],
    foreignKeys = [
        ForeignKey(
            entity = BlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["blockId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CycleStateEntity(
    val blockId: String,
    val pkg: String,
    val usedMs: Long,
    val windowStartedAt: Instant,
    val lockedUntil: Instant?,
)

@Entity(tableName = "block_events", indices = [Index("at")])
data class BlockEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val blockId: String?,
    val reason: String,
    val at: Instant,
)

@Entity(tableName = "usage_day", primaryKeys = ["date", "pkg"])
data class UsageDayEntity(
    val date: LocalDate,
    val pkg: String,
    val foregroundMs: Long,
    val opens: Int,
    /** Unlocks of the day whose first opened app was [pkg] (Insights, Unlocks tab). */
    @ColumnInfo(defaultValue = "0") val firstAfterUnlock: Int = 0,
    /** Epoch millis the app last left the foreground that day; 0 when unknown (Insights, "last used"). */
    @ColumnInfo(defaultValue = "0") val lastUsedAt: Long = 0,
    /** Length of that last stretch in the foreground; 0 when unknown. */
    @ColumnInfo(defaultValue = "0") val lastSessionMs: Long = 0,
)

@Entity(tableName = "usage_hour", primaryKeys = ["date", "hour"])
data class UsageHourEntity(
    val date: LocalDate,
    val hour: Int,
    val foregroundMs: Long,
    val unlocks: Int,
)

@Entity(tableName = "usage_totals")
data class UsageTotalsEntity(
    @PrimaryKey val date: LocalDate,
    val totalMs: Long,
    val opens: Int,
    val unlocks: Int,
)

/** A block with its app join rows, as loaded by the DAOs. */
data class BlockWithApps(
    @Embedded val block: BlockEntity,
    @Relation(parentColumn = "id", entityColumn = "blockId")
    val apps: List<BlockAppEntity>,
)
