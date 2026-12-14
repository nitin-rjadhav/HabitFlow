package com.ofalvai.habittracker.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.fail
import org.junit.Test

class QuantityBackupValidationTest {
    private val date = LocalDate.parse("2026-12-14")
    private val goal = QuantityGoal(100, 25, "reps")
    private val day = QuantityDay(1, date, ZoneId.of("Asia/Kolkata"), goal)
    private val instant = Instant.parse("2026-12-14T05:00:00Z")
    private val actions = listOf(BackupActionReference(7, 1, instant),
        BackupActionReference(8, 2, instant))
    private val payload = QuantityBackupCandidate(
        listOf(BackupQuantityGoal(1, date, goal)),
        listOf(BackupQuantityDay(10, day, 7, false)),
        listOf(BackupQuantityEntry(10, "a", 1, 125, instant, "MANUAL"),
            BackupQuantityEntry(10, "b", 2, -25, instant, "MANUAL"))
    )

    @Test fun validLedgerAndLegacyHabitCanCoexist() {
        validateQuantityBackup(setOf(1, 2), actions, payload)
        validateQuantityBackup(setOf(2), actions.filter { it.habitId == 2 },
            QuantityBackupCandidate(emptyList(), emptyList(), emptyList()))
    }

    @Test fun rejectsDuplicateIdsOrOrphans() {
        rejects { check(payload.copy(entries = payload.entries + payload.entries.first())) }
        rejects { check(payload.copy(entries = payload.entries.map { it.copy(dayId = 99) })) }
        rejects { check(payload.copy(days = payload.days + payload.days.first().copy(id = 11))) }
        rejects { check(payload.copy(goals = payload.goals + payload.goals.first())) }
        rejects { validateQuantityBackup(setOf(1, 2), actions + actions.first(), payload) }
    }

    @Test fun rejectsInvalidLedgerOrUnsupportedProvenance() {
        rejects { check(payload.copy(entries = listOf(payload.entries.first().copy(sequence = 2)))) }
        rejects { check(payload.copy(entries = listOf(payload.entries.first().copy(delta = -25)))) }
        rejects { check(payload.copy(entries = payload.entries.map { it.copy(source = "HEALTH_CONNECT") })) }
    }

    @Test fun rejectsWrongOrMissingCompletionProjection() {
        rejects { check(payload.copy(days = listOf(payload.days.first().copy(completionActionId = 8)))) }
        rejects { check(payload.copy(days = listOf(payload.days.first().copy(completionActionId = null)))) }
        rejects { check(payload.copy(days = listOf(payload.days.first().copy(suppressed = true)))) }
        rejects { check(payload.copy(entries = listOf(payload.entries.first().copy(delta = 25)))) }
        rejects { validateQuantityBackup(setOf(1, 2),
            actions + BackupActionReference(9, 1, instant), payload) }
    }

    @Test fun validatesHistoricalTargetAndRejectsUnitConversion() {
        val changed = BackupQuantityGoal(1, date.plusDays(1), goal.copy(target = 150))
        check(payload.copy(goals = payload.goals + changed))
        rejects { check(payload.copy(goals = listOf(changed))) }
        rejects { check(payload.copy(goals = payload.goals + changed.copy(goal = goal.copy(unit = "ml")))) }
    }

    private fun check(value: QuantityBackupCandidate) = validateQuantityBackup(setOf(1, 2), actions, value)
    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected invalid backup to be rejected") }
        catch (_: IllegalArgumentException) { }
    }
}
