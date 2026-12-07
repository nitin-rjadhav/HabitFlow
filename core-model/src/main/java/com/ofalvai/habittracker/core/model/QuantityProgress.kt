package com.ofalvai.habittracker.core.model

/**
 * Quantities are stored as scaled integer units, never floating-point totals.
 * For example, 250 ml is 250 units at scale 0; 1.25 km is 125 units at scale 2.
 * The scale and unit must be stable for a recorded day.
 */
data class QuantityGoal(
    val target: Long,
    val increment: Long,
    val unit: String,
    val scale: Int = 0
) {
    init {
        require(target > 0) { "Target must be positive" }
        require(increment > 0) { "Increment must be positive" }
        require(unit.isNotBlank()) { "Unit must not be blank" }
        require(scale in 0..3) { "Unsupported quantity precision" }
    }
}

/** Pure daily calculation; persistence and day assignment belong to the caller. */
data class QuantityProgress(val goal: QuantityGoal, val total: Long = 0) {
    init {
        require(total >= 0) { "Total must not be negative" }
    }

    val completed: Boolean get() = total >= goal.target
    val remaining: Long get() = if (completed) 0 else goal.target - total

    /** For rendering only. Completion always uses the exact integer total. */
    val fraction: Double get() = if (completed) 1.0 else total.toDouble() / goal.target.toDouble()

    fun increment(): QuantityProgress = applyDelta(goal.increment)

    /** Completing an already completed day preserves overachievement. */
    fun complete(): QuantityProgress = if (completed) this else applyDelta(remaining)

    /** Positive increments and explicit negative corrections, with checked arithmetic. */
    fun applyDelta(delta: Long): QuantityProgress {
        require(delta != 0L) { "Delta must be nonzero" }
        require(delta >= -total) { "Correction exceeds recorded total" }
        require(delta <= Long.MAX_VALUE - total) { "Quantity overflow" }
        return copy(total = total + delta)
    }
}
