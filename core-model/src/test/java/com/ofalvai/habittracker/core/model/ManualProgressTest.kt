package com.ofalvai.habittracker.core.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ManualProgressTest {
    private val day = QuantityDay(42, LocalDate.of(2026, 12, 7),
        ZoneId.of("Asia/Kolkata"), QuantityGoal(100, 25, "reps"))
    private val now = Instant.parse("2026-12-07T10:00:00Z")
    private fun op(token: String, command: ManualProgressCommand) =
        ManualProgressOperation(token, day, command, now)

    @Test fun projectionChangesOnlyAtThresholdCrossings() {
        val first = planManualProgress(day, 0, true, op("1", ManualProgressCommand.Increment))
        assertEquals(25L, first.delta)
        assertEquals(QuantityProjectionChange.None, first.projection)
        val fourth = planManualProgress(day, 75, true, op("4", ManualProgressCommand.Increment))
        assertEquals(100L, fourth.progress.total)
        assertEquals(QuantityProjectionChange.CreateOwnedAction, fourth.projection)
        val fifth = planManualProgress(day, 100, true, op("5", ManualProgressCommand.Increment))
        assertEquals(125L, fifth.progress.total)
        assertEquals(QuantityProjectionChange.None, fifth.projection)
        val corrected = planManualProgress(day, 125, true, op("6", ManualProgressCommand.Correction(50)))
        assertEquals(75L, corrected.progress.total)
        assertEquals(QuantityProjectionChange.RemoveOwnedAction, corrected.projection)
    }

    @Test fun completeAddsOnlyRemainingAndReplayedNoOpCannotRecompleteCorrectedDay() {
        val complete = op("complete", ManualProgressCommand.Complete)
        val result = planManualProgress(day, 60, true, complete)
        assertEquals(40L, result.delta)
        assertEquals(QuantityProjectionChange.CreateOwnedAction, result.projection)
        val noop = op("noop", ManualProgressCommand.Complete)
        assertEquals(0L, planManualProgress(day, 125, true, noop).delta)
        val replay = planManualProgress(day, 75, true, noop, previousOperation = noop)
        assertTrue(replay.replay)
        assertEquals(75L, replay.progress.total)
        assertEquals(QuantityProjectionChange.None, replay.projection)
    }

    @Test fun repeatedIncrementDoesNotDoubleCountAndConflictingTokenFails() {
        val operation = op("same", ManualProgressCommand.Increment)
        val replay = planManualProgress(day, 50, true, operation, previousOperation = operation)
        assertEquals(0L, replay.delta)
        assertEquals(50L, replay.progress.total)
        rejects {
            planManualProgress(day, 50, true, operation.copy(command = ManualProgressCommand.Complete),
                previousOperation = operation)
        }
    }

    @Test fun inactiveHabitWrongSnapshotAndInvalidCorrectionFail() {
        rejects { planManualProgress(day, 0, false, op("1", ManualProgressCommand.Increment)) }
        rejects { planManualProgress(day, 0, true, op("2", ManualProgressCommand.Correction(1))) }
        rejects { planManualProgress(day.copy(goal = QuantityGoal(200, 25, "reps")),
            0, true, op("3", ManualProgressCommand.Increment)) }
        rejects { ManualProgressCommand.Correction(0) }
    }

    @Test fun frozenDayUsesLocalMidnightAndDstNotFixed24Hours() {
        assertFalse(day.contains(Instant.parse("2026-12-06T18:29:59Z")))
        assertTrue(day.contains(Instant.parse("2026-12-06T18:30:00Z")))
        assertFalse(day.contains(Instant.parse("2026-12-07T18:30:00Z")))
        val dst = day.copy(date = LocalDate.of(2026, 3, 8), zoneId = ZoneId.of("America/New_York"))
        val start = dst.date.atStartOfDay(dst.zoneId).toInstant()
        val end = dst.date.plusDays(1).atStartOfDay(dst.zoneId).toInstant()
        assertEquals(23L, Duration.between(start, end).toHours())
        assertTrue(dst.contains(end.minusSeconds(1)))
        assertFalse(dst.contains(end))
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected invalid operation") }
        catch (_: IllegalArgumentException) { /* expected */ }
    }
}
