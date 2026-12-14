package com.ofalvai.habittracker.feature.misc.export

import com.ofalvai.habittracker.core.database.entity.Action
import com.ofalvai.habittracker.core.database.entity.Habit
import com.ofalvai.habittracker.core.model.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class QuantityZipCodecTest {
    private val date = LocalDate.parse("2026-12-14")
    private val timestamp = Instant.parse("2026-12-14T06:00:00Z")
    private val goal = QuantityGoal(100, 25, "reps, count")
    private val habit = Habit(1, "Push-ups", Habit.Color.Green, 0, false, "line 1\nline 2")
    private val payload = QuantityBackupCandidate(
        listOf(BackupQuantityGoal(1, date, goal)),
        listOf(BackupQuantityDay(10, QuantityDay(1, date, ZoneId.of("Asia/Kolkata"), goal), 7, false)),
        listOf(BackupQuantityEntry(10, "a", 1, 125, timestamp, "MANUAL"),
            BackupQuantityEntry(10, "b", 2, -25, timestamp, "MANUAL"))
    )
    private val backup = QuantityZipBackup(listOf(habit), listOf(Action(7, 1, timestamp)), payload)

    @Test fun v2RoundTripPreservesHistoricalData() {
        val out = ByteArrayOutputStream()
        QuantityZipCodec.write(out, backup)
        assertEquals(backup, QuantityZipCodec.read(ByteArrayInputStream(out.toByteArray())))
    }

    @Test fun readsLegacyV1AsBinaryWithoutDroppingActions() {
        val out = ByteArrayOutputStream()
        ArchiveHandler.writeBackup(out, BackupContent(
            CSVHandler.exportHabitList(backup.habits).toString(),
            CSVHandler.exportActionList(backup.actions).toString(),
            BackupContent.Metadata(1)))
        val result = QuantityZipCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(backup.habits, result.habits)
        assertEquals(backup.actions, result.actions)
        assertTrue(result.quantities.goals.isEmpty())
        assertTrue(result.quantities.entries.isEmpty())
    }

    @Test fun rejectsMissingMembersAndUnsupportedVersion() {
        rejects { readZip(mapOf("metadata.txt" to "backup_version=2")) }
        rejects { readZip(base("backup_version=3")) }
        rejects { readZip(base("backup_version=1\nbackup_version=2")) }
        rejects { readZip(base("backup_version=2")) }
    }

    @Test fun rejectsMalformedLegacyRowsAndUnexpectedQuantityData() {
        rejects { readZip(base("backup_version=1") + ("habits.csv" to "wrong\n1")) }
        rejects { readZip(base("backup_version=1") + ("quantity_days.csv" to "unexpected")) }
        rejects { readZip(base("backup_version=1") + ("habits.csv" to
            "id,name,color,order,archived,notes\n1,Test,Green,0,maybe,")) }
    }

    @Test fun invalidPayloadIsRejectedBeforeWriting() {
        val out = ByteArrayOutputStream()
        rejects { QuantityZipCodec.write(out, backup.copy(quantities =
            payload.copy(entries = payload.entries + payload.entries.first()))) }
        assertEquals(0, out.size())
    }

    private fun base(metadata: String) = mapOf(
        "metadata.txt" to metadata,
        "habits.csv" to CSVHandler.exportHabitList(backup.habits).toString(),
        "actions.csv" to CSVHandler.exportActionList(backup.actions).toString())

    private fun readZip(files: Map<String, String>): QuantityZipBackup {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry()
            }
        }
        return QuantityZipCodec.read(ByteArrayInputStream(out.toByteArray()))
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected invalid backup rejection") }
        catch (_: IllegalArgumentException) { }
    }
}
