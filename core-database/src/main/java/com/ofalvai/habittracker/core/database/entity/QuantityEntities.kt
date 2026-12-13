package com.ofalvai.habittracker.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Candidate schema only: deliberately not registered in AppDatabase until
// migration, backup and legacy caller gates are satisfied.
@Entity(
    tableName = "QuantityGoalHistory",
    primaryKeys = ["habit_id", "effective_date"],
    foreignKeys = [ForeignKey(entity = Habit::class, parentColumns = ["id"],
        childColumns = ["habit_id"], onDelete = ForeignKey.CASCADE)]
)
data class QuantityGoalHistoryEntity(
    val habit_id: Int,
    val effective_date: String,
    val target: Long,
    val increment: Long,
    val unit: String,
    val scale: Int
)

@Entity(
    tableName = "QuantityDay",
    foreignKeys = [
        ForeignKey(entity = Habit::class, parentColumns = ["id"],
            childColumns = ["habit_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Action::class, parentColumns = ["id"],
            childColumns = ["completion_action_id"], onDelete = ForeignKey.SET_NULL)
    ],
    indices = [Index(value = ["habit_id", "local_date"], unique = true),
        Index(value = ["completion_action_id"], unique = true)]
)
data class QuantityDayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habit_id: Int,
    val local_date: String,
    val zone_id: String,
    val target: Long,
    val increment: Long,
    val unit: String,
    val scale: Int,
    val completion_action_id: Int?,
    val completion_suppressed: Boolean
)

@Entity(
    tableName = "QuantityProgressEntry",
    foreignKeys = [ForeignKey(entity = QuantityDayEntity::class,
        parentColumns = ["id"], childColumns = ["day_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["day_id", "sequence"], unique = true)]
)
data class QuantityProgressEntryEntity(
    @PrimaryKey val id: String,
    val day_id: Long,
    val delta: Long,
    val sequence: Long,
    val recorded_at: Long,
    val source: String
)

// Separate receipt: even a zero-delta Complete must be replay-safe.
// Receipts are local-only, excluded from ZIP exports.
@Entity(
    tableName = "QuantityOperationReceipt",
    foreignKeys = [ForeignKey(entity = QuantityDayEntity::class,
        parentColumns = ["id"], childColumns = ["day_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("day_id")]
)
data class QuantityOperationReceiptEntity(
    @PrimaryKey val token: String,
    val day_id: Long,
    val command: String,
    val correction_amount: Long?,
    val recorded_at: Long
)
