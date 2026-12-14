package com.ofalvai.habittracker.feature.misc.export

import com.ofalvai.habittracker.core.database.entity.Action
import com.ofalvai.habittracker.core.database.entity.Habit
import com.ofalvai.habittracker.core.model.*
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVPrinter
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal data class QuantityZipBackup(
    val habits: List<Habit>,
    val actions: List<Action>,
    val quantities: QuantityBackupCandidate
)

/** Candidate codec only: no production export/restore calls until migration gates pass. */
internal object QuantityZipCodec {
    private const val MAX_TOTAL_BYTES = 32 * 1024 * 1024
    private const val MAX_MEMBERS = 64
    private val format = CSVFormat.DEFAULT.builder().setRecordSeparator("\n").build()
    private val habitHeader = listOf("id", "name", "color", "order", "archived", "notes")
    private val actionHeader = listOf("id", "habit_id", "timestamp")
    private val goalHeader = listOf("habit_id", "effective_date", "target", "increment", "unit", "scale")
    private val dayHeader = listOf("id", "habit_id", "local_date", "zone_id", "target", "increment", "unit", "scale", "completion_action_id", "suppressed")
    private val entryHeader = listOf("day_id", "id", "sequence", "delta", "recorded_at", "source")
    private val baseNames = setOf("metadata.txt", "habits.csv", "actions.csv")
    private val quantityNames = setOf("quantity_goals.csv", "quantity_days.csv", "quantity_entries.csv")

    fun write(output: OutputStream, backup: QuantityZipBackup) {
        validate(backup)
        val files = linkedMapOf(
            "metadata.txt" to "backup_version=2",
            "habits.csv" to CSVHandler.exportHabitList(backup.habits.sortedBy { it.id }).toString(),
            "actions.csv" to CSVHandler.exportActionList(backup.actions.sortedBy { it.id }).toString(),
            "quantity_goals.csv" to csv(goalHeader, backup.quantities.goals
                .sortedWith(compareBy({ it.habitId }, { it.effectiveDate })).map {
                    listOf(it.habitId, it.effectiveDate, it.goal.target, it.goal.increment, it.goal.unit, it.goal.scale)
                }),
            "quantity_days.csv" to csv(dayHeader, backup.quantities.days.sortedBy { it.id }.map {
                val day = it.day
                listOf(it.id, day.habitId, day.date, day.zoneId.id, day.goal.target, day.goal.increment,
                    day.goal.unit, day.goal.scale, it.completionActionId ?: "", it.suppressed)
            }),
            "quantity_entries.csv" to csv(entryHeader, backup.quantities.entries
                .sortedWith(compareBy({ it.dayId }, { it.sequence })).map {
                    listOf(it.dayId, it.id, it.sequence, it.delta, it.recordedAt.toEpochMilli(), it.source)
                })
        ).mapValues { it.value.toByteArray(Charsets.UTF_8) }
        require(files.values.sumOf { it.size.toLong() } <= MAX_TOTAL_BYTES) { "Backup too large" }
        ZipOutputStream(output).use { zip ->
            for ((name, bytes) in files) {
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    fun read(input: InputStream): QuantityZipBackup {
        val files = readMembers(input)
        require(files.keys.containsAll(baseNames)) { "Missing required backup member" }
        val versions = files.getValue("metadata.txt").lineSequence()
            .filter { it.startsWith("backup_version=") }.toList()
        require(versions.size == 1) { "Invalid backup version metadata" }
        val version = versions.single().substringAfter("=").toIntOrNull()
        require(version == 1 || version == 2) { "Unsupported backup version" }
        if (version == 2) {
            require(files.keys == baseNames + quantityNames) { "Invalid v2 members" }
        } else {
            require(files.keys.none { it in quantityNames }) { "Unexpected quantities in v1" }
        }
        val habits = rows(files.getValue("habits.csv"), habitHeader).map {
            Habit(it[0].toInt(), it[1], Habit.Color.valueOf(it[2]), it[3].toInt(), bool(it[4]), it[5])
        }
        val actions = rows(files.getValue("actions.csv"), actionHeader).map {
            Action(it[0].toInt(), it[1].toInt(), Instant.ofEpochMilli(it[2].toLong()))
        }
        val quantities = if (version == 1) QuantityBackupCandidate(emptyList(), emptyList(), emptyList())
        else QuantityBackupCandidate(
            rows(files.getValue("quantity_goals.csv"), goalHeader).map {
                BackupQuantityGoal(it[0].toInt(), LocalDate.parse(it[1]), goal(it, 2))
            },
            rows(files.getValue("quantity_days.csv"), dayHeader).map {
                BackupQuantityDay(it[0].toLong(), QuantityDay(it[1].toInt(), LocalDate.parse(it[2]),
                    ZoneId.of(it[3]), goal(it, 4)), it[8].takeIf { id -> id.isNotEmpty() }?.toInt(), bool(it[9]))
            },
            rows(files.getValue("quantity_entries.csv"), entryHeader).map {
                BackupQuantityEntry(it[0].toLong(), it[1], it[2].toLong(), it[3].toLong(),
                    Instant.ofEpochMilli(it[4].toLong()), it[5])
            }
        )
        return QuantityZipBackup(habits, actions, quantities).also(::validate)
    }

    private fun validate(backup: QuantityZipBackup) {
        val ids = backup.habits.map { it.id }.toSet()
        require(ids.size == backup.habits.size) { "Duplicate habit" }
        require(backup.actions.all { Instant.ofEpochMilli(it.timestamp.toEpochMilli()) == it.timestamp } &&
            backup.quantities.entries.all { Instant.ofEpochMilli(it.recordedAt.toEpochMilli()) == it.recordedAt }) {
            "Unsupported timestamp precision"
        }
        validateQuantityBackup(ids, backup.actions.map { BackupActionReference(it.id, it.habit_id, it.timestamp) },
            backup.quantities)
    }

    private fun goal(row: List<String>, offset: Int) = QuantityGoal(row[offset].toLong(),
        row[offset + 1].toLong(), row[offset + 2], row[offset + 3].toInt())

    private fun bool(value: String): Boolean = when (value) {
        "true" -> true
        "false" -> false
        else -> throw IllegalArgumentException("Invalid boolean")
    }

    private fun csv(header: List<String>, rows: List<List<Any>>): String {
        val result = StringBuilder()
        CSVPrinter(result, format).use { printer ->
            printer.printRecord(header)
            rows.forEach { printer.printRecord(it) }
        }
        return result.toString()
    }

    private fun rows(value: String, header: List<String>): List<List<String>> =
        format.parse(value.reader()).use { parser ->
            val records = parser.map { it.toList() }
            require(records.firstOrNull() == header) { "Invalid CSV header" }
            records.drop(1).also { all ->
                require(all.all { it.size == header.size }) { "Invalid CSV row width" }
            }
        }

    private fun readMembers(input: InputStream): Map<String, String> {
        val files = linkedMapOf<String, String>()
        var count = 0
        var total = 0L
        val seen = mutableSetOf<String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= MAX_MEMBERS && seen.add(entry.name)) { "Too many or duplicate ZIP members" }
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = zip.read(buffer)
                    if (n == -1) break
                    total += n
                    require(total <= MAX_TOTAL_BYTES) { "Backup too large" }
                    if (!entry.isDirectory && entry.name in baseNames + quantityNames) bytes.write(buffer, 0, n)
                }
                if (!entry.isDirectory) {
                    files[entry.name] = if (entry.name in baseNames + quantityNames)
                        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
                    else ""
                } else {
                    // Track unknown directory members as well; v2 is exact.
                    files[entry.name] = ""
                }
                zip.closeEntry()
            }
        }
        return files
    }
}
