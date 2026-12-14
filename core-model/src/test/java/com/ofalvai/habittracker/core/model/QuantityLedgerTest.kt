package com.ofalvai.habittracker.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class QuantityLedgerTest {
    private val goal = QuantityGoal(100, 25, "reps")

    @Test fun replaysOverachievementAndCorrection() {
        val result = replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", 125, 1), StoredQuantityDelta("b", -50, 2)
        ))
        assertEquals(75L, result.total)
        assertFalse(result.completed)
    }

    @Test fun rejectsInvalidHistoryEvenIfFinalTotalWouldBeValid() {
        rejects { replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", -25, 1), StoredQuantityDelta("b", 100, 2)
        )) }
    }

    @Test fun rejectsDuplicateAndBlankIdsAndZeroDelta() {
        rejects { replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", 25, 1), StoredQuantityDelta("a", 25, 2)
        )) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta(" ", 25, 1))) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("a", 0, 1))) }
    }

    @Test fun rejectsOverflowAndHandlesEmptyLedger() {
        rejects { replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", Long.MAX_VALUE, 1), StoredQuantityDelta("b", 1, 2)
        )) }
        assertEquals(0L, replayQuantityLedger(goal, emptyList()).total)
    }

    @Test fun rejectsGapsDuplicatesAndReorderedSequences() {
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("a", 25, 0))) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("a", 25, 2))) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("a", 25, 1), StoredQuantityDelta("b", 25, 1))) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("a", 25, 1), StoredQuantityDelta("b", 25, 3))) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("b", 25, 2), StoredQuantityDelta("a", 25, 1))) }
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected invalid ledger to be rejected") }
        catch (_: IllegalArgumentException) { }
    }
}
