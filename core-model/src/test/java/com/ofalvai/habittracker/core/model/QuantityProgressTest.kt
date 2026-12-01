package com.ofalvai.habittracker.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class QuantityProgressTest {
    private val pushUps = QuantityGoal(100, 25, "reps")

    @Test
    fun fourSetsReachTargetOnlyOnFourthIncrement() {
        var progress = QuantityProgress(pushUps)
        repeat(3) {
            progress = progress.increment()
            assertFalse(progress.completed)
            assertEquals((it + 1) * 25L, progress.total)
        }
        progress = progress.increment()
        assertTrue(progress.completed)
        assertEquals(100L, progress.total)
        assertEquals(0L, progress.remaining)
    }

    @Test
    fun overachievementIsRetainedAndDisplayFractionIsCapped() {
        val progress = QuantityProgress(pushUps, 100).increment()
        assertEquals(125L, progress.total)
        assertEquals(1.0, progress.fraction, 0.0)
        assertEquals(progress, progress.complete())
    }

    @Test
    fun completeAddsOnlyRemainingAndCorrectionCanUndoCompletion() {
        val progress = QuantityProgress(pushUps, 60).complete()
        assertEquals(100L, progress.total)
        val corrected = progress.applyDelta(-25)
        assertEquals(75L, corrected.total)
        assertFalse(corrected.completed)
        assertEquals(0.75, corrected.fraction, 0.0)
        assertEquals(25L, corrected.remaining)
    }

    @Test
    fun scaledUnitsAccumulateExactly() {
        val goal = QuantityGoal(125, 25, "km", scale = 2)
        var progress = QuantityProgress(goal)
        repeat(5) { progress = progress.increment() }
        assertEquals(125L, progress.total)
        assertTrue(progress.completed)
    }

    @Test
    fun invalidValuesAndOverflowAreRejected() {
        rejects { QuantityGoal(0, 1, "reps") }
        rejects { QuantityGoal(1, 0, "reps") }
        rejects { QuantityGoal(1, 1, " ") }
        rejects { QuantityGoal(1, 1, "reps", -1) }
        rejects { QuantityProgress(pushUps, -1) }
        rejects { QuantityProgress(pushUps, 25).applyDelta(-26) }
        rejects { QuantityProgress(pushUps).applyDelta(Long.MIN_VALUE) }
        rejects { QuantityProgress(pushUps, Long.MAX_VALUE).increment() }
        rejects { QuantityProgress(pushUps).applyDelta(0) }
    }

    private fun rejects(block: () -> Unit) {
        try {
            block()
            fail("Expected invalid quantity to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
