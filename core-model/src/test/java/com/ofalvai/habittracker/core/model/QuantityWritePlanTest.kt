package com.ofalvai.habittracker.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class QuantityWritePlanTest {
    private val day = QuantityDay(1, LocalDate.parse("2026-12-14"),
        ZoneId.of("Asia/Kolkata"), QuantityGoal(100, 25, "reps"))
    private val empty = QuantityProjectionSnapshot(null, false, 0, false)
    private val completed = QuantityProjectionSnapshot(7, true, 1, false)
    private val full = listOf(StoredQuantityDelta("a", 100, 1))
    private fun op(command: ManualProgressCommand) = ManualProgressOperation(
        "token", day, command, Instant.parse("2026-12-14T05:00:00Z"))

    @Test fun thresholdCreatesOneProjectionAndNextSequence() {
        val result = prepareQuantityWrite(op(ManualProgressCommand.Increment), true,
            listOf(StoredQuantityDelta("a", 75, 1)), empty)
        assertEquals(2L, result.sequence)
        assertEquals(100L, result.mutation.progress.total)
        assertEquals(QuantityProjectionChange.CreateOwnedAction, result.mutation.projection)
        assertTrue(result.writeReceipt)
    }

    @Test fun correctionRemovesOnlyOwnedProjection() {
        val result = prepareQuantityWrite(op(ManualProgressCommand.Correction(25)), true,
            full, completed)
        assertEquals(75L, result.mutation.progress.total)
        assertEquals(QuantityProjectionChange.RemoveOwnedAction, result.mutation.projection)
    }

    @Test fun noOpCompleteWritesReceiptButRetryDoesNot() {
        val command = op(ManualProgressCommand.Complete)
        val noOp = prepareQuantityWrite(command, true, full, completed)
        assertNull(noOp.sequence)
        assertTrue(noOp.writeReceipt)
        val retry = prepareQuantityWrite(command, true, full, completed, command)
        assertNull(retry.sequence)
        assertTrue(retry.mutation.replay)
        assertFalse(retry.writeReceipt)
    }

    @Test fun rejectsLegacyActionMissingProjectionAndSuppression() {
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), true,
            emptyList(), empty.copy(actionsInDay = 1)) }
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), true, full, empty) }
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), true, full,
            completed.copy(actionsInDay = 2)) }
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), true, full,
            completed.copy(ownedActionInDay = false)) }
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), true,
            emptyList(), empty.copy(suppressed = true)) }
    }

    @Test fun rejectsCorruptLedgerAndArchivedHabit() {
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), true,
            listOf(StoredQuantityDelta("a", 25, 2)), empty) }
        rejects { prepareQuantityWrite(op(ManualProgressCommand.Increment), false, emptyList(), empty) }
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected preflight rejection") }
        catch (_: IllegalArgumentException) { }
    }
}
