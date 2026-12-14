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
import com.ofalvai.habittracker.core.database.entity.QuantityDayEntity
import com.ofalvai.habittracker.core.database.entity.QuantityGoalHistoryEntity
import com.ofalvai.habittracker.core.database.entity.QuantityOperationReceiptEntity
import com.ofalvai.habittracker.core.database.entity.QuantityProgressEntryEntity
import com.ofalvai.habittracker.core.model.ManualProgressCommand
import com.ofalvai.habittracker.core.model.ManualProgressOperation
import com.ofalvai.habittracker.core.model.QuantityDay
import com.ofalvai.habittracker.core.model.QuantityGoal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Isolated test schema only. AppDatabase remains v8.
@Database(
    entities = [Habit::class, Action::class, QuantityGoalHistoryEntity::class,
        QuantityDayEntity::class, QuantityProgressEntryEntity::class,
        QuantityOperationReceiptEntity::class],
    version = 1, exportSchema = false
)
@TypeConverters(EntityTypeConverters::class)
internal abstract class QuantityCandidateTestDatabase : RoomDatabase() {
    abstract fun quantityStorage(): QuantityStorageCandidate
}

@RunWith(AndroidJUnit4::class)
class QuantityTransactionCandidateTest {
    private lateinit var db: QuantityCandidateTestDatabase
    private lateinit var storage: QuantityStorageCandidate
    private lateinit var coordinator: QuantityTransactionCandidate
    private val day = QuantityDay(1, LocalDate.parse("2026-12-14"),
        ZoneId.of("Asia/Kolkata"), QuantityGoal(100, 25, "reps"))
    private val now = Instant.parse("2026-12-14T05:00:00.123456Z")
    private val date = day.date.toString()

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            QuantityCandidateTestDatabase::class.java).build()
        storage = db.quantityStorage()
        coordinator = QuantityTransactionCandidate(db, storage)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO Habit (id,name,color,`order`,archived,notes) VALUES (1,'Push-ups','Green',0,0,''),(2,'Legacy','Blue',1,0,'')")
        sql.execSQL("INSERT INTO QuantityGoalHistory VALUES (1,'2026-12-14',100,25,'reps',0)")
        sql.execSQL("INSERT INTO Action (id,habit_id,timestamp) VALUES (7,2,1000)")
    }

    @After fun teardown() { db.close() }

    private fun operation(token: String, command: ManualProgressCommand = ManualProgressCommand.Increment) =
        ManualProgressOperation(token, day, command, now)

    @Test fun incrementsProjectOnceAndCorrectionPreservesUnrelatedAction() = runTest {
        repeat(4) { index ->
            val result = coordinator.apply(operation("set-$index"))
            assertEquals((index + 1) * 25L, result.progress.total)
        }
        val row = requireNotNull(storage.findDay(1, date))
        assertNotNull(row.completion_action_id)
        assertEquals(1L, count("Action WHERE habit_id=1"))
        val noOp = coordinator.apply(operation("complete", ManualProgressCommand.Complete))
        assertEquals(0L, noOp.delta)
        assertNotNull(storage.receipt("complete"))
        assertEquals(4, storage.entries(row.id).size)
        val corrected = coordinator.apply(operation("undo", ManualProgressCommand.Correction(25)))
        assertEquals(75L, corrected.progress.total)
        assertNull(storage.findDay(1, date)?.completion_action_id)
        assertEquals(0L, count("Action WHERE habit_id=1"))
        assertEquals(1L, count("Action WHERE id=7 AND habit_id=2"))
        assertEquals(listOf(1L,2L,3L,4L,5L), storage.entries(row.id).map { it.sequence })
    }

    @Test fun concurrentSameTokenWritesOnlyOneEntryAndReceipt() = runTest {
        val request = operation("same-token")
        val results = coroutineScope {
            val a = async { coordinator.apply(request) }
            val b = async { coordinator.apply(request) }
            listOf(a.await(), b.await())
        }
        assertEquals(1, results.count { it.replay })
        val row = requireNotNull(storage.findDay(1, date))
        assertEquals(25L, storage.entries(row.id).single().delta)
        assertEquals(1L, count("QuantityOperationReceipt"))
        assertEquals(now.toEpochMilli(), storage.receipt("same-token")?.recorded_at)
    }

    @Test fun receiptFailureRollsBackDayEntryAndProjection() = runTest {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_receipt BEFORE INSERT ON QuantityOperationReceipt BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END"
        )
        try {
            coordinator.apply(operation("fail", ManualProgressCommand.Complete))
            fail("Expected transaction failure")
        } catch (_: SQLiteConstraintException) { }
        assertNull(storage.findDay(1, date))
        assertEquals(0L, count("QuantityProgressEntry"))
        assertEquals(0L, count("QuantityOperationReceipt"))
        assertEquals(0L, count("Action WHERE habit_id=1"))
        assertEquals(1L, count("Action WHERE id=7"))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_receipt")
        assertTrue(coordinator.apply(operation("fail", ManualProgressCommand.Complete)).progress.completed)
    }

    @Test fun rejectsTokenReuseAndUnexpectedLegacyActionWithoutMutation() = runTest {
        coordinator.apply(operation("same"))
        rejects { coordinator.apply(operation("same", ManualProgressCommand.Complete)) }
        val row = requireNotNull(storage.findDay(1, date))
        db.openHelper.writableDatabase.execSQL("INSERT INTO Action (habit_id,timestamp) VALUES (1,${now.toEpochMilli()})")
        rejects { coordinator.apply(operation("new")) }
        assertEquals(1, storage.entries(row.id).size)
        assertNull(storage.receipt("new"))
        assertEquals(1L, count("Action WHERE habit_id=1"))
    }

    @Test fun historicalGoalRemainsFrozenAfterNextDayTargetChange() = runTest {
        coordinator.apply(operation("first"))
        val tomorrow = day.date.plusDays(1)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO QuantityGoalHistory VALUES (1,'$tomorrow',150,30,'reps',0)")
        val changedDay = day.copy(date = tomorrow, goal = QuantityGoal(150, 30, "reps"))
        val next = operation("next").copy(day = changedDay, recordedAt = now.plusSeconds(86400))
        assertEquals(30L, coordinator.apply(next).progress.total)
        val historical = operation("past").copy(recordedAt = now.plusSeconds(86400))
        assertEquals(50L, coordinator.apply(historical).progress.total)
        val previous = requireNotNull(storage.findDay(1, date))
        val current = requireNotNull(storage.findDay(1, tomorrow.toString()))
        assertEquals(100L, previous.target)
        assertEquals(25L, previous.increment)
        assertEquals(150L, current.target)
        assertEquals(30L, current.increment)
        assertEquals(0L, count("Action WHERE habit_id=1"))
    }

    @Test fun futureDayAndArchivedHabitRejectWithoutCreatingRows() = runTest {
        val tomorrow = day.date.plusDays(1)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO QuantityGoalHistory VALUES (1,'$tomorrow',100,25,'reps',0)")
        rejects { coordinator.apply(operation("future").copy(day = day.copy(date = tomorrow))) }
        assertNull(storage.findDay(1, tomorrow.toString()))
        sql.execSQL("UPDATE Habit SET archived=1 WHERE id=1")
        rejects { coordinator.apply(operation("archived")) }
        assertNull(storage.findDay(1, date))
        assertEquals(0L, count("QuantityDay"))
        assertEquals(0L, count("QuantityOperationReceipt"))
        assertEquals(0L, count("QuantityProgressEntry"))
    }

    @Test fun retryOfNoOpCompletionDoesNotConsumeSequenceOrCreateAction() = runTest {
        coordinator.apply(operation("complete", ManualProgressCommand.Complete))
        val noOp = operation("no-op", ManualProgressCommand.Complete)
        assertEquals(0L, coordinator.apply(noOp).delta)
        assertTrue(coordinator.apply(noOp).replay)
        coordinator.apply(operation("extra"))
        val row = requireNotNull(storage.findDay(1, date))
        assertEquals(listOf(1L, 2L), storage.entries(row.id).map { it.sequence })
        assertEquals(listOf(100L, 25L), storage.entries(row.id).map { it.delta })
        assertEquals(3L, count("QuantityOperationReceipt"))
        assertEquals(1L, count("Action WHERE habit_id=1"))
    }

    private fun count(tableAndCondition: String): Long =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $tableAndCondition").use {
            check(it.moveToFirst()); it.getLong(0)
        }

    private suspend fun rejects(block: suspend () -> Unit) {
        try { block(); fail("Expected rejected operation") }
        catch (_: IllegalArgumentException) { }
    }
}
