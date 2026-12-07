package com.ofalvai.habittracker.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Immutable day identity and goal snapshot. A later config or timezone change
 * must not reinterpret this day's entries. Persistence assigns this once. */
data class QuantityDay(
    val habitId: HabitId,
    val date: LocalDate,
    val zoneId: ZoneId,
    val goal: QuantityGoal
) {
    init { require(habitId > 0) }

    fun contains(instant: Instant): Boolean =
        !instant.isBefore(date.atStartOfDay(zoneId).toInstant()) &&
            instant.isBefore(date.plusDays(1).atStartOfDay(zoneId).toInstant())
}

sealed class ManualProgressCommand {
    object Increment : ManualProgressCommand()
    object Complete : ManualProgressCommand()
    data class Correction(val amount: Long) : ManualProgressCommand() {
        init { require(amount > 0) }
    }
}

/** One locally generated operation token per deliberate user action; retries reuse it. */
data class ManualProgressOperation(
    val token: String,
    val day: QuantityDay,
    val command: ManualProgressCommand,
    val recordedAt: Instant
) {
    init { require(token.isNotBlank()) }
}

/** Completion projection refers ONLY to the Action owned by the quantitative day. */
enum class QuantityProjectionChange { None, CreateOwnedAction, RemoveOwnedAction }

data class ManualProgressPlan(
    val operation: ManualProgressOperation,
    val delta: Long,
    val progress: QuantityProgress,
    val projection: QuantityProjectionChange,
    val replay: Boolean
)

/**
 * Pure transaction planner. The caller must load the current total, active habit,
 * frozen day and token receipt in one database transaction, apply the delta and
 * projection atomically, and retain the receipt even for a no-op Complete.
 * No-op and replay produce no progress entry.
 *
 * A correction intentionally targets the day's total; individual-entry
 * correction provenance will be provided by the persistence layer.
 */
fun planManualProgress(
    day: QuantityDay,
    total: Long,
    active: Boolean,
    operation: ManualProgressOperation,
    previousOperation: ManualProgressOperation? = null
): ManualProgressPlan {
    require(operation.day == day) { "Operation does not match recorded day" }
    val before = QuantityProgress(day.goal, total)
    if (previousOperation != null) {
        require(previousOperation == operation) { "Operation token reused for a different request" }
        return ManualProgressPlan(operation, 0, before, QuantityProjectionChange.None, true)
    }
    require(active) { "Archived habits cannot receive progress" }
    val after = when (val command = operation.command) {
        ManualProgressCommand.Increment -> before.increment()
        ManualProgressCommand.Complete -> before.complete()
        is ManualProgressCommand.Correction -> before.applyDelta(-command.amount)
    }
    val projection = when {
        !before.completed && after.completed -> QuantityProjectionChange.CreateOwnedAction
        before.completed && !after.completed -> QuantityProjectionChange.RemoveOwnedAction
        else -> QuantityProjectionChange.None
    }
    return ManualProgressPlan(operation, after.total - before.total, after, projection, false)
}
