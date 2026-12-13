package com.ofalvai.habittracker.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class QuantityLedgerTest {
    private val goal = QuantityGoal(100, 25, "reps")

    @Test fun replaysOverachievementAndCorrection() {
        val result = replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", 125), StoredQuantityDelta("b", -50)
        ))
        assertEquals(75L, result.total)
        assertFalse(result.completed)
    }

    @Test fun rejectsInvalidHistoryEvenIfFinalTotalWouldBeValid() {
        rejects { replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", -25), StoredQuantityDelta("b", 100)
        )) }
    }

    @Test fun rejectsDuplicateAndBlankIdsAndZeroDelta() {
        rejects { replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", 25), StoredQuantityDelta("a", 25)
        )) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta(" ", 25))) }
        rejects { replayQuantityLedger(goal, listOf(StoredQuantityDelta("a", 0))) }
    }

    @Test fun rejectsOverflowAndHandlesEmptyLedger() {
        rejects { replayQuantityLedger(goal, listOf(
            StoredQuantityDelta("a", Long.MAX_VALUE), StoredQuantityDelta("b", 1)
        )) }
        assertEquals(0L, replayQuantityLedger(goal, emptyList()).total)
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected invalid ledger to be rejected") }
        catch (_: IllegalArgumentException) { }
    }
}
