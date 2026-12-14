package com.ofalvai.habittracker.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.ofalvai.habittracker.core.database.entity.Action
import com.ofalvai.habittracker.core.database.entity.Habit
import com.ofalvai.habittracker.core.database.entity.QuantityDayEntity
import com.ofalvai.habittracker.core.database.entity.QuantityGoalHistoryEntity
import com.ofalvai.habittracker.core.database.entity.QuantityProgressEntryEntity
import com.ofalvai.habittracker.core.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class QuantityDatabaseBackup(
    val habits: List<Habit>,
    val actions: List<Action>,
    val quantities: QuantityBackupCandidate
)

@Dao
internal interface QuantityBackupStorageCandidate {
    @Query("SELECT * FROM Habit ORDER BY id")
    suspend fun habits(): List<Habit>

    @Query("SELECT * FROM Action ORDER BY id")
    suspend fun actions(): List<Action>

    @Query("SELECT * FROM QuantityGoalHistory ORDER BY habit_id, effective_date")
    suspend fun goals(): List<QuantityGoalHistoryEntity>

    @Query("SELECT * FROM QuantityDay ORDER BY id")
    suspend fun days(): List<QuantityDayEntity>

    @Query("SELECT * FROM QuantityProgressEntry ORDER BY day_id, sequence")
    suspend fun entries(): List<QuantityProgressEntryEntity>

    // Cascades remove old local-only receipts and health provenance.
    @Query("DELETE FROM Habit")
    suspend fun clearHabits()

    @Insert suspend fun insertHabits(rows: List<Habit>)
    @Insert suspend fun insertActions(rows: List<Action>)
    @Insert suspend fun insertGoals(rows: List<QuantityGoalHistoryEntity>)
    @Insert suspend fun insertDays(rows: List<QuantityDayEntity>)
    @Insert suspend fun insertEntries(rows: List<QuantityProgressEntryEntity>)
}

/**
 * Staged storage only. Construct with the DAO from the same Room database.
 * AppDatabase remains v8; there is no production call site.
 */
internal class QuantityBackupRepositoryCandidate(
    private val database: RoomDatabase,
    private val storage: QuantityBackupStorageCandidate
) {
    suspend fun snapshot(): QuantityDatabaseBackup = database.withTransaction {
        QuantityDatabaseBackup(
            storage.habits(), storage.actions(),
            QuantityBackupCandidate(
                storage.goals().map {
                    BackupQuantityGoal(it.habit_id, LocalDate.parse(it.effective_date),
                        QuantityGoal(it.target, it.increment, it.unit, it.scale))
                },
                storage.days().map {
                    BackupQuantityDay(it.id, QuantityDay(it.habit_id, LocalDate.parse(it.local_date),
                        ZoneId.of(it.zone_id), QuantityGoal(it.target, it.increment, it.unit, it.scale)),
                        it.completion_action_id, it.completion_suppressed)
                },
                storage.entries().map {
                    BackupQuantityEntry(it.day_id, it.id, it.sequence, it.delta,
                        Instant.ofEpochMilli(it.recorded_at), it.source)
                }
            )
        ).also(::validate)
    }

    suspend fun restore(backup: QuantityDatabaseBackup) {
        // Freeze input and prepare rows before clearing existing data.
        val copy = QuantityDatabaseBackup(backup.habits.toList(), backup.actions.toList(),
            QuantityBackupCandidate(backup.quantities.goals.toList(),
                backup.quantities.days.toList(), backup.quantities.entries.toList()))
        validate(copy)
        val goals = copy.quantities.goals.map {
            QuantityGoalHistoryEntity(it.habitId, it.effectiveDate.toString(), it.goal.target,
                it.goal.increment, it.goal.unit, it.goal.scale)
        }
        val days = copy.quantities.days.map {
            val day = it.day
            QuantityDayEntity(it.id, day.habitId, day.date.toString(), day.zoneId.id,
                day.goal.target, day.goal.increment, day.goal.unit, day.goal.scale,
                it.completionActionId, it.suppressed)
        }
        val entries = copy.quantities.entries.map {
            QuantityProgressEntryEntity(it.id, it.dayId, it.delta, it.sequence,
                it.recordedAt.toEpochMilli(), it.source)
        }
        database.withTransaction {
            storage.clearHabits()
            storage.insertHabits(copy.habits)
            storage.insertActions(copy.actions)
            storage.insertGoals(goals)
            storage.insertDays(days)
            storage.insertEntries(entries)
        }
    }

    private fun validate(backup: QuantityDatabaseBackup) {
        val ids = backup.habits.map { it.id }.toSet()
        require(ids.size == backup.habits.size) { "Duplicate habit identity" }
        require(backup.actions.all { Instant.ofEpochMilli(it.timestamp.toEpochMilli()) == it.timestamp } &&
            backup.quantities.entries.all { Instant.ofEpochMilli(it.recordedAt.toEpochMilli()) == it.recordedAt }) {
            "Unsupported timestamp precision"
        }
        validateQuantityBackup(ids,
            backup.actions.map { BackupActionReference(it.id, it.habit_id, it.timestamp) },
            backup.quantities)
    }
}
