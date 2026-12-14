package com.ofalvai.habittracker.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.ofalvai.habittracker.core.database.entity.Action
import com.ofalvai.habittracker.core.database.entity.QuantityDayEntity
import com.ofalvai.habittracker.core.database.entity.QuantityGoalHistoryEntity
import com.ofalvai.habittracker.core.database.entity.QuantityOperationReceiptEntity
import com.ofalvai.habittracker.core.database.entity.QuantityProgressEntryEntity

/**
 * Staged storage primitives, deliberately not exposed by AppDatabase.
 * A future repository must call these within one Room withTransaction block,
 * validate the frozen day and replay the ledger before allocating a sequence.
 * No REPLACE or IGNORE: conflicts must abort the entire transaction.
 */
@Dao
internal interface QuantityStorageCandidate {
    @Query("SELECT COUNT(*) FROM Habit WHERE id = :habitId AND archived = 0")
    suspend fun countActiveHabit(habitId: Int): Int

    @Query("SELECT * FROM QuantityGoalHistory WHERE habit_id = :habitId AND effective_date <= :date ORDER BY effective_date DESC LIMIT 1")
    suspend fun effectiveGoal(habitId: Int, date: String): QuantityGoalHistoryEntity?

    @Query("SELECT * FROM QuantityDay WHERE habit_id = :habitId AND local_date = :date LIMIT 1")
    suspend fun findDay(habitId: Int, date: String): QuantityDayEntity?

    @Query("SELECT * FROM QuantityProgressEntry WHERE day_id = :dayId ORDER BY sequence ASC")
    suspend fun entries(dayId: Long): List<QuantityProgressEntryEntity>

    @Query("SELECT * FROM QuantityOperationReceipt WHERE token = :token LIMIT 1")
    suspend fun receipt(token: String): QuantityOperationReceiptEntity?

    @Insert
    suspend fun insertDay(day: QuantityDayEntity): Long

    @Insert
    suspend fun insertEntry(entry: QuantityProgressEntryEntity)

    @Insert
    suspend fun insertReceipt(receipt: QuantityOperationReceiptEntity)

    @Query("SELECT * FROM Action WHERE id = :actionId AND habit_id = :habitId")
    suspend fun ownedAction(actionId: Int, habitId: Int): Action?

    @Query("SELECT COUNT(*) FROM Action WHERE habit_id = :habitId AND timestamp >= :startMillis AND timestamp < :endMillis")
    suspend fun countActionsInDay(habitId: Int, startMillis: Long, endMillis: Long): Int

    @Insert
    suspend fun insertProjection(action: Action): Long

    @Query("UPDATE QuantityDay SET completion_action_id = :actionId WHERE id = :dayId AND habit_id = :habitId AND completion_action_id IS NULL AND completion_suppressed = 0 AND EXISTS (SELECT 1 FROM Action WHERE id = :actionId AND habit_id = :habitId)")
    suspend fun attachProjection(dayId: Long, habitId: Int, actionId: Int): Int

    // FK SET NULL clears the day link. A caller must require exactly one deleted
    // row and roll back on mismatch. Never delete a legacy/unowned Action.
    @Query("DELETE FROM Action WHERE id = :actionId AND habit_id = :habitId AND EXISTS (SELECT 1 FROM QuantityDay WHERE id = :dayId AND habit_id = :habitId AND completion_action_id = :actionId)")
    suspend fun deleteOwnedProjection(dayId: Long, habitId: Int, actionId: Int): Int
}
