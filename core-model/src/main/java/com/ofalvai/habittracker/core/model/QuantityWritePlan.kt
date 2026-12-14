package com.ofalvai.habittracker.core.model

/** The persistence caller must establish ownership and count all Action rows
 * in the frozen day's interval before calling this preflight. */
data class QuantityProjectionSnapshot(
    val ownedActionId: Int?,
    val ownedActionInDay: Boolean,
    val actionsInDay: Int,
    val suppressed: Boolean
)

data class QuantityWritePlan(
    val mutation: ManualProgressPlan,
    val sequence: Long?,
    val writeReceipt: Boolean
)

/** Validate stored ledger and projection before any mutation. Fail closed on
 * unexpected legacy Actions or suppression until reconciliation is specified. */
fun prepareQuantityWrite(
    operation: ManualProgressOperation,
    active: Boolean,
    entries: List<StoredQuantityDelta>,
    snapshot: QuantityProjectionSnapshot,
    previousOperation: ManualProgressOperation? = null
): QuantityWritePlan {
    val progress = replayQuantityLedger(operation.day.goal, entries)
    require(!snapshot.suppressed) { "Suppressed day requires explicit reconciliation" }
    if (progress.completed) {
        require(snapshot.ownedActionId != null && snapshot.ownedActionInDay &&
            snapshot.actionsInDay == 1) { "Completed day has inconsistent projection" }
    } else {
        require(snapshot.ownedActionId == null && !snapshot.ownedActionInDay &&
            snapshot.actionsInDay == 0) { "Uncompleted day has unexpected Action" }
    }
    val mutation = planManualProgress(
        operation.day, progress.total, active, operation, previousOperation
    )
    return QuantityWritePlan(
        mutation,
        if (mutation.delta == 0L) null else entries.size.toLong() + 1L,
        !mutation.replay
    )
}
