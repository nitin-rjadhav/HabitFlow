package com.ofalvai.habittracker.core.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercise the candidate SQL against a real Room-created v8 database.
 * This is deliberately not a registered Room v9 migration or schema-identity
 * validation; those remain activation gates.
 */
@RunWith(AndroidJUnit4::class)
class QuantityMigrationCandidateTest {
    @Test
    fun candidateSqlPreservesLegacyRowsAndEnforcesQuantityRelationships() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val db = database.openHelper.writableDatabase
            assertEquals(1L, scalar(db, "PRAGMA foreign_keys"))
            assertEquals(8, db.version)
            db.execSQL("INSERT INTO Habit (id,name,color,`order`,archived,notes) VALUES (1,'Legacy','Green',0,0,'keep'), (2,'Quantity','Blue',1,0,'')")
            db.execSQL("INSERT INTO Action (id,habit_id,timestamp) VALUES (10,1,1000), (20,2,2000)")
            db.execSQL("INSERT INTO ExerciseHabitMapping (habit_id,exercise_kind,minimum_duration_minutes,zone_id) VALUES (1,'RUNNING',30,'Asia/Kolkata')")
            db.execSQL("INSERT INTO ExerciseSourceRecord (habit_id,local_date,provider_record_id) VALUES (1,'2026-12-14','synthetic-source')")
            db.execSQL("INSERT INTO ExerciseAutoCompletionLedger (habit_id,local_date,action_id,duration_millis,source_record_count) VALUES (1,'2026-12-14',NULL,1800000,1)")

            db.beginTransaction()
            try {
                QUANTITY_MIGRATION_8_9_CANDIDATE.migrate(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            assertEquals(2L, scalar(db, "SELECT COUNT(*) FROM Habit"))
            assertEquals(2L, scalar(db, "SELECT COUNT(*) FROM Action"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM Habit WHERE id=1 AND notes='keep'"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM ExerciseHabitMapping"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM ExerciseSourceRecord"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM ExerciseAutoCompletionLedger WHERE action_id IS NULL"))
            assertEquals(0L, scalar(db, "SELECT COUNT(*) FROM QuantityGoalHistory"))
            assertEquals(0L, scalar(db, "SELECT COUNT(*) FROM QuantityDay"))

            db.execSQL("INSERT INTO QuantityGoalHistory VALUES (2,'2026-12-14',100,25,'reps',0)")
            db.execSQL("INSERT INTO QuantityDay (id,habit_id,local_date,zone_id,target,increment,unit,scale,completion_action_id,completion_suppressed) VALUES (30,2,'2026-12-14','Asia/Kolkata',100,25,'reps',0,20,0)")
            db.execSQL("INSERT INTO QuantityProgressEntry VALUES ('entry-1',30,100,1,2000,'MANUAL')")
            db.execSQL("INSERT INTO QuantityOperationReceipt VALUES ('token-1',30,'Complete',NULL,2000)")
            rejects { db.execSQL("INSERT INTO QuantityDay (habit_id,local_date,zone_id,target,increment,unit,scale,completion_suppressed) VALUES (2,'2026-12-14','Asia/Kolkata',100,25,'reps',0,0)") }
            rejects { db.execSQL("INSERT INTO QuantityProgressEntry VALUES ('entry-2',30,25,1,2000,'MANUAL')") }
            rejects { db.execSQL("INSERT INTO QuantityOperationReceipt VALUES ('token-1',30,'Complete',NULL,2000)") }
            rejects { db.execSQL("INSERT INTO QuantityProgressEntry VALUES ('orphan',999,25,1,2000,'MANUAL')") }

            db.execSQL("DELETE FROM Action WHERE id=20")
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM QuantityDay WHERE id=30 AND completion_action_id IS NULL"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM QuantityProgressEntry"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM QuantityOperationReceipt"))

            db.execSQL("DELETE FROM Habit WHERE id=2")
            for (table in listOf("QuantityGoalHistory", "QuantityDay", "QuantityProgressEntry", "QuantityOperationReceipt")) {
                assertEquals(table, 0L, scalar(db, "SELECT COUNT(*) FROM $table"))
            }
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM Action WHERE id=10 AND habit_id=1"))
            assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM ExerciseAutoCompletionLedger WHERE habit_id=1 AND action_id IS NULL"))
            db.query("PRAGMA foreign_key_check").use { assertTrue(!it.moveToFirst()) }
            assertEquals(8, db.version)
        } finally {
            database.close()
        }
    }

    private fun scalar(db: SupportSQLiteDatabase, sql: String): Long =
        db.query(sql).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }

    private fun rejects(block: () -> Unit) {
        try {
            block()
            fail("Expected SQLite constraint rejection")
        } catch (_: SQLiteConstraintException) {
            // Expected: the candidate schema rejected a duplicate or orphan.
        }
    }
}
