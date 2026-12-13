package com.ofalvai.habittracker.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Candidate additive migration. Not registered until Room/ZIP v2 gates pass. */
internal val QUANTITY_MIGRATION_8_9_CANDIDATE = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS QuantityGoalHistory (habit_id INTEGER NOT NULL, effective_date TEXT NOT NULL, target INTEGER NOT NULL, increment INTEGER NOT NULL, unit TEXT NOT NULL, scale INTEGER NOT NULL, PRIMARY KEY(habit_id, effective_date), FOREIGN KEY(habit_id) REFERENCES Habit(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE TABLE IF NOT EXISTS QuantityDay (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, habit_id INTEGER NOT NULL, local_date TEXT NOT NULL, zone_id TEXT NOT NULL, target INTEGER NOT NULL, increment INTEGER NOT NULL, unit TEXT NOT NULL, scale INTEGER NOT NULL, completion_action_id INTEGER, completion_suppressed INTEGER NOT NULL, FOREIGN KEY(habit_id) REFERENCES Habit(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(completion_action_id) REFERENCES Action(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_QuantityDay_habit_id_local_date ON QuantityDay(habit_id, local_date)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_QuantityDay_completion_action_id ON QuantityDay(completion_action_id)")
        db.execSQL("CREATE TABLE IF NOT EXISTS QuantityProgressEntry (id TEXT NOT NULL PRIMARY KEY, day_id INTEGER NOT NULL, delta INTEGER NOT NULL, sequence INTEGER NOT NULL, recorded_at INTEGER NOT NULL, source TEXT NOT NULL, FOREIGN KEY(day_id) REFERENCES QuantityDay(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_QuantityProgressEntry_day_id_sequence ON QuantityProgressEntry(day_id, sequence)")
        db.execSQL("CREATE TABLE IF NOT EXISTS QuantityOperationReceipt (token TEXT NOT NULL PRIMARY KEY, day_id INTEGER NOT NULL, command TEXT NOT NULL, correction_amount INTEGER, recorded_at INTEGER NOT NULL, FOREIGN KEY(day_id) REFERENCES QuantityDay(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_QuantityOperationReceipt_day_id ON QuantityOperationReceipt(day_id)")
    }
}
