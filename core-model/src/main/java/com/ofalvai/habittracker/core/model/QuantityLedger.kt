package com.ofalvai.habittracker.core.model

/**
 * Validates a persisted day's ledger before a mutation or restore. Input must
 * be in durable application order, not wall-clock order (clocks can change).
 * No database or UI side effects.
 */
data class StoredQuantityDelta(val id: String, val delta: Long, val sequence: Long)

fun replayQuantityLedger(goal: QuantityGoal, entries: List<StoredQuantityDelta>): QuantityProgress {
    val seen = mutableSetOf<String>()
    var progress = QuantityProgress(goal)
    for ((index, entry) in entries.withIndex()) {
        require(entry.sequence == index.toLong() + 1L) { "Invalid ledger sequence" }
        require(entry.id.isNotBlank() && seen.add(entry.id)) { "Invalid or duplicate entry ID" }
        progress = progress.applyDelta(entry.delta)
    }
    return progress
}
