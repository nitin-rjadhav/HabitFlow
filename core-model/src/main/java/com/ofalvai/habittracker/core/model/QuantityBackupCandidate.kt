package com.ofalvai.habittracker.core.model

import java.time.Instant
import java.time.LocalDate

/** Staged ZIP v2 payload. Only manual quantity records are eligible here.
 * Provider identities, health mappings, and operation receipts are deliberately
 * absent. A later privacy-reviewed format must handle imported contributions.
 */
data class BackupQuantityGoal(val habitId: Int, val effectiveDate: LocalDate, val goal: QuantityGoal)
data class BackupQuantityEntry(
    val dayId: Long,
    val id: String,
    val sequence: Long,
    val delta: Long,
    val recordedAt: Instant,
    val source: String
)
data class BackupQuantityDay(
    val id: Long,
    val day: QuantityDay,
    val completionActionId: Int?,
    val suppressed: Boolean
)
data class BackupActionReference(val id: Int, val habitId: Int, val timestamp: Instant)

data class QuantityBackupCandidate(
    val goals: List<BackupQuantityGoal>,
    val days: List<BackupQuantityDay>,
    val entries: List<BackupQuantityEntry>
)

/**
 * Validate the entire parsed payload before a restore transaction. Fail closed
 * on unsupported health provenance, duplicate identities and mismatched goal
 * history. This neither serializes ZIP files nor writes to a database.
 */
fun validateQuantityBackup(
    habitIds: Set<Int>,
    actions: List<BackupActionReference>,
    payload: QuantityBackupCandidate
) {
    require(habitIds.all { it > 0 }) { "Invalid habit identity" }
    val actionById = actions.associateBy { it.id }
    require(actionById.size == actions.size && actions.all { it.id > 0 && it.habitId in habitIds }) {
        "Invalid action identities"
    }
    val goalKeys = mutableSetOf<Pair<Int, LocalDate>>()
    for (row in payload.goals) {
        require(row.habitId in habitIds && goalKeys.add(row.habitId to row.effectiveDate)) {
            "Invalid or duplicate goal history"
        }
    }
    val goalsByHabit = payload.goals.groupBy { it.habitId }.mapValues { (_, rows) ->
        val sorted = rows.sortedBy { it.effectiveDate }
        val first = sorted.first().goal
        require(sorted.all { it.goal.unit == first.unit && it.goal.scale == first.scale }) {
            "Unit conversion is not supported"
        }
        sorted
    }
    val daysById = payload.days.associateBy { it.id }
    require(daysById.size == payload.days.size && payload.days.all { it.id > 0 }) {
        "Invalid or duplicate day identity"
    }
    val dayKeys = mutableSetOf<Pair<Int, LocalDate>>()
    val entryIds = mutableSetOf<String>()
    for (entry in payload.entries) {
        require(entry.dayId in daysById && entry.id.isNotBlank() && entryIds.add(entry.id)) {
            "Invalid or duplicate progress entry"
        }
        require(entry.source == "MANUAL") { "Unsupported progress provenance" }
    }
    val entriesByDay = payload.entries.groupBy { it.dayId }
    val actionIds = mutableSetOf<Int>()
    val actionsByHabit = actions.groupBy { it.habitId }
    for (row in payload.days) {
        val day = row.day
        require(day.habitId in habitIds && dayKeys.add(day.habitId to day.date)) {
            "Invalid or duplicate local day"
        }
        require(day.date.atStartOfDay(day.zoneId).toInstant() <
            day.date.plusDays(1).atStartOfDay(day.zoneId).toInstant()) { "Invalid day interval" }
        val history = requireNotNull(goalsByHabit[day.habitId]) { "Missing goal history" }
        val effective = requireNotNull(history.lastOrNull { it.effectiveDate <= day.date }) {
            "Missing effective goal"
        }
        require(effective.goal == day.goal) { "Frozen goal mismatch" }
        val ledger = entriesByDay[row.id].orEmpty().sortedBy { it.sequence }
        val progress = replayQuantityLedger(day.goal, ledger.map {
            StoredQuantityDelta(it.id, it.delta, it.sequence)
        })
        require(!row.suppressed) { "Suppressed completion is not supported by manual backup" }
        val inDay = actionsByHabit[day.habitId].orEmpty().filter { day.contains(it.timestamp) }
        if (progress.completed) {
            val actionId = requireNotNull(row.completionActionId) { "Missing completion projection" }
            require(actionIds.add(actionId) && inDay.size == 1 && inDay.single().id == actionId) {
                "Invalid completion projection"
            }
        } else {
            require(row.completionActionId == null && inDay.isEmpty()) { "Unexpected completion projection" }
        }
    }
    // Every action for a quantitative habit must be backed by an owned day
    // projection. Conversion of existing binary habits is not yet supported.
    for (action in actions) {
        if (action.habitId !in goalsByHabit || action.id in actionIds) continue
        // Original timezone is unknowable for unowned legacy timestamps.
        // New quantitative habits cannot contain unowned actions; fail closed
        // until a reviewed conversion policy can distinguish legacy history.
        throw IllegalArgumentException("Unowned action for quantitative habit")
    }
}
