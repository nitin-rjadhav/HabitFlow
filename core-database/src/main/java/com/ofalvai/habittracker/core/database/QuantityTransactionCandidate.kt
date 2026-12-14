package com.ofalvai.habittracker.core.database

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.ofalvai.habittracker.core.database.entity.Action
import com.ofalvai.habittracker.core.database.entity.QuantityDayEntity
import com.ofalvai.habittracker.core.database.entity.QuantityOperationReceiptEntity
import com.ofalvai.habittracker.core.database.entity.QuantityProgressEntryEntity
import com.ofalvai.habittracker.core.model.*
import java.time.Instant
import java.time.LocalTime
import java.util.UUID

/**
 * Staged coordinator only. DAO and entities must belong to the same Room
 * database; no construction or runtime registration until activation gates.
 */
internal class QuantityTransactionCandidate(
    private val database: RoomDatabase,
    private val storage: QuantityStorageCandidate
) {
    suspend fun apply(request: ManualProgressOperation): ManualProgressPlan = database.withTransaction {
        // Persist and compare receipts at the database timestamp precision.
        val operation = request.copy(recordedAt = Instant.ofEpochMilli(request.recordedAt.toEpochMilli()))
        val day = operation.day
        require(day.date <= operation.recordedAt.atZone(day.zoneId).toLocalDate()) {
            "Future day is not writable"
        }
        val date = day.date.toString()
        val start = day.date.atStartOfDay(day.zoneId).toInstant()
        val end = day.date.plusDays(1).atStartOfDay(day.zoneId).toInstant()
        require(start < end) { "Invalid local day interval" }
        val active = storage.countActiveHabit(day.habitId) == 1
        val receipt = storage.receipt(operation.token)
        val existing = storage.findDay(day.habitId, date)
        val row = if (existing != null) existing else {
            require(receipt == null && active) { "Missing day or inactive habit" }
            val goal = requireNotNull(storage.effectiveGoal(day.habitId, date))
            require(QuantityGoal(goal.target, goal.increment, goal.unit, goal.scale) == day.goal) {
                "Goal changed before write"
            }
            require(storage.countActionsInDay(day.habitId, start.toEpochMilli(), end.toEpochMilli()) == 0) {
                "Unowned completion exists"
            }
            val created = QuantityDayEntity(habit_id = day.habitId, local_date = date,
                zone_id = day.zoneId.id, target = day.goal.target, increment = day.goal.increment,
                unit = day.goal.unit, scale = day.goal.scale, completion_action_id = null,
                completion_suppressed = false)
            created.copy(id = storage.insertDay(created))
        }
        require(row.zone_id == day.zoneId.id && row.local_date == date && row.habit_id == day.habitId &&
            QuantityGoal(row.target, row.increment, row.unit, row.scale) == day.goal) {
            "Frozen day mismatch"
        }
        val command = when (operation.command) {
            ManualProgressCommand.Increment -> "Increment"
            ManualProgressCommand.Complete -> "Complete"
            is ManualProgressCommand.Correction -> "Correction"
        }
        val amount = (operation.command as? ManualProgressCommand.Correction)?.amount
        val expectedReceipt = QuantityOperationReceiptEntity(operation.token, row.id, command,
            amount, operation.recordedAt.toEpochMilli())
        if (receipt != null) require(receipt == expectedReceipt) { "Operation token reused" }

        val entries = storage.entries(row.id).map { StoredQuantityDelta(it.id, it.delta, it.sequence) }
        val owned = row.completion_action_id?.let { storage.ownedAction(it, day.habitId) }
        val snapshot = QuantityProjectionSnapshot(row.completion_action_id,
            owned != null && day.contains(owned.timestamp),
            storage.countActionsInDay(day.habitId, start.toEpochMilli(), end.toEpochMilli()),
            row.completion_suppressed)
        val plan = prepareQuantityWrite(operation, active, entries, snapshot,
            if (receipt == null) null else operation)
        val sequence = plan.sequence
        if (sequence != null) {
            storage.insertEntry(QuantityProgressEntryEntity(UUID.randomUUID().toString(), row.id,
                plan.mutation.delta, sequence, operation.recordedAt.toEpochMilli(), "MANUAL"))
        }
        when (plan.mutation.projection) {
            QuantityProjectionChange.None -> Unit
            QuantityProjectionChange.CreateOwnedAction -> {
                val timestamp = day.date.atTime(LocalTime.NOON).atZone(day.zoneId).toInstant()
                require(day.contains(timestamp))
                val id = storage.insertProjection(Action(habit_id = day.habitId, timestamp = timestamp))
                require(id in 1L..Int.MAX_VALUE.toLong()) { "Action ID out of range" }
                check(storage.attachProjection(row.id, day.habitId, id.toInt()) == 1)
            }
            QuantityProjectionChange.RemoveOwnedAction -> check(
                storage.deleteOwnedProjection(row.id, day.habitId, requireNotNull(row.completion_action_id)) == 1
            )
        }
        if (plan.writeReceipt) storage.insertReceipt(expectedReceipt)
        plan.mutation
    }
}
