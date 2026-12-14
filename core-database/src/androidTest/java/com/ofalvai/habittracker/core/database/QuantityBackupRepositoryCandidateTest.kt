package com.ofalvai.habittracker.core.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ofalvai.habittracker.core.database.entity.Action
import com.ofalvai.habittracker.core.database.entity.Habit
import com.ofalvai.habittracker.core.database.entity.ExerciseHabitMappingEntity
import com.ofalvai.habittracker.core.database.entity.ExerciseSourceRecordEntity
import com.ofalvai.habittracker.core.database.entity.ExerciseAutoCompletionLedger
import com.ofalvai.habittracker.core.database.entity.QuantityGoalHistoryEntity
import com.ofalvai.habittracker.core.database.entity.QuantityDayEntity
import com.ofalvai.habittracker.core.database.entity.QuantityProgressEntryEntity
import com.ofalvai.habittracker.core.database.entity.QuantityOperationReceiptEntity
import com.ofalvai.habittracker.core.model.BackupQuantityGoal
import com.ofalvai.habittracker.core.model.BackupQuantityDay
import com.ofalvai.habittracker.core.model.BackupQuantityEntry
import com.ofalvai.habittracker.core.model.QuantityBackupCandidate
import com.ofalvai.habittracker.core.model.QuantityDay
import com.ofalvai.habittracker.core.model.QuantityGoal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@Database(
    entities = [Habit::class, Action::class, ExerciseHabitMappingEntity::class,
        ExerciseSourceRecordEntity::class, ExerciseAutoCompletionLedger::class,
        QuantityGoalHistoryEntity::class, QuantityDayEntity::class,
        QuantityProgressEntryEntity::class, QuantityOperationReceiptEntity::class],
    version = 1, exportSchema = false
)
@TypeConverters(EntityTypeConverters::class)
internal abstract class QuantityBackupTestDatabase : RoomDatabase() {
    abstract fun backupStorage(): QuantityBackupStorageCandidate
}

@RunWith(AndroidJUnit4::class)
class QuantityBackupRepositoryCandidateTest {
    private lateinit var db: QuantityBackupTestDatabase
    private lateinit var repository: QuantityBackupRepositoryCandidate
    private val date = LocalDate.parse("2026-12-14")
    private val time = Instant.parse("2026-12-14T05:00:00Z")
    private val goal = QuantityGoal(100, 25, "reps")
    private val backup = QuantityDatabaseBackup(
        listOf(Habit(1, "Push-ups", Habit.Color.Green, 0, false, "note"),
            Habit(2, "Run", Habit.Color.Blue, 1, false, "")),
        listOf(Action(10, 1, time), Action(20, 2, time)),
        QuantityBackupCandidate(
            listOf(BackupQuantityGoal(1, date, goal)),
            listOf(BackupQuantityDay(30, QuantityDay(1, date, ZoneId.of("Asia/Kolkata"), goal), 10, false)),
            listOf(BackupQuantityEntry(30, "a", 1, 125, time, "MANUAL"),
                BackupQuantityEntry(30, "b", 2, -25, time, "MANUAL"))
        )
    )

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            QuantityBackupTestDatabase::class.java).build()
        repository = QuantityBackupRepositoryCandidate(db, db.backupStorage())
    }

    @After fun teardown() { db.close() }

    @Test fun roundTripPreservesProgressButClearsLocalOnlyMetadata() = runTest {
        repository.restore(backup)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO QuantityOperationReceipt VALUES ('local-token',30,'Complete',NULL,1000)")
        sql.execSQL("INSERT INTO ExerciseHabitMapping VALUES (2,'RUNNING',30,'Asia/Kolkata')")
        sql.execSQL("INSERT INTO ExerciseSourceRecord VALUES (2,'2026-12-14','synthetic-source')")
        sql.execSQL("INSERT INTO ExerciseAutoCompletionLedger (habit_id,local_date,action_id,duration_millis,source_record_count) VALUES (2,'2026-12-14',20,1800000,1)")
        val snapshot = repository.snapshot()
        assertEquals(backup, snapshot)
        repository.restore(snapshot)
        assertEquals(backup, repository.snapshot())
        for (table in listOf("QuantityOperationReceipt", "ExerciseHabitMapping",
            "ExerciseSourceRecord", "ExerciseAutoCompletionLedger")) {
            assertEquals(table, 0L, count(table))
        }
    }

    @Test fun invalidBackupCannotReplaceExistingRows() = runTest {
        repository.restore(backup)
        try {
            repository.restore(backup.copy(quantities = backup.quantities.copy(entries = emptyList())))
            fail("Expected invalid backup")
        } catch (_: IllegalArgumentException) { }
        assertEquals(backup, repository.snapshot())
    }

    @Test fun failedFinalInsertRollsBackEntireReplacementIncludingReceipts() = runTest {
        repository.restore(backup)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO QuantityOperationReceipt VALUES ('local-token',30,'Complete',NULL,1000)")
        sql.execSQL("CREATE TRIGGER reject_backup_entry BEFORE INSERT ON QuantityProgressEntry BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        val replacement = backup.copy(habits = backup.habits.map { it.copy(name = "replacement") })
        try {
            repository.restore(replacement)
            fail("Expected restore failure")
        } catch (_: SQLiteConstraintException) { }
        assertEquals(backup, repository.snapshot())
        assertEquals(1L, count("QuantityOperationReceipt"))
    }

    @Test fun legacyBackupRestoresBinaryHabitsAndRemovesQuantities() = runTest {
        repository.restore(backup)
        val legacy = QuantityDatabaseBackup(listOf(backup.habits.last()), listOf(backup.actions.last()),
            QuantityBackupCandidate(emptyList(), emptyList(), emptyList()))
        repository.restore(legacy)
        assertEquals(legacy, repository.snapshot())
        assertEquals(0L, count("QuantityDay"))
        assertEquals(0L, count("QuantityProgressEntry"))
    }

    private fun count(table: String): Long =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use {
            check(it.moveToFirst()); it.getLong(0)
        }
}
