package com.ofalvai.habittracker.core.model

import org.junit.Assert.*
import org.junit.Test

class QuantityGoalDraftTest {
    @Test fun pushupsWaterAndDecimalTargetsAreExact() {
        assertEquals(QuantityGoal(100, 25, "reps"), validateQuantityGoalDraft(QuantityGoalDraft("100", "25", "reps")).goal)
        assertEquals(QuantityGoal(12, 1, "glasses"), validateQuantityGoalDraft(QuantityGoalDraft("12", "1", "glasses")).goal)
        assertEquals(QuantityGoal(150, 25, "km", 2), validateQuantityGoalDraft(QuantityGoalDraft("1.5", "0.25", " km ")).goal)
    }

    @Test fun commaDecimalAndFormattingRoundTrip() {
        val goal = QuantityGoal(125, 25, "km", 2)
        val draft = QuantityGoalDraft(formatQuantityAmount(goal.target, goal.scale, ','),
            formatQuantityAmount(goal.increment, goal.scale, ','), goal.unit)
        assertEquals(goal, validateQuantityGoalDraft(draft, ',').goal)
        assertNull(validateQuantityGoalDraft(QuantityGoalDraft("1.2", "0,1", "km"), ',').goal)
    }

    @Test fun rejectsInvalidAndOverflowAmounts() {
        for (value in listOf("", "0", "-1", "1e3", "1,000", "NaN", "1.0001", "9223372036854775808")) {
            assertNull(value, validateQuantityGoalDraft(QuantityGoalDraft(value, "1", "reps")).goal)
        }
        assertNull(validateQuantityGoalDraft(QuantityGoalDraft("9223372036854775807", "0.1", "reps")).goal)
        assertEquals(QuantityInputError.ExcessPrecision,
            validateQuantityGoalDraft(QuantityGoalDraft("1", "0.0001", "km")).incrementError)
    }

    @Test fun existingGoalRetainsUnitAndScale() {
        val old = QuantityGoal(100, 25, "km", 2)
        assertEquals(QuantityGoal(200, 50, "km", 2),
            validateQuantityGoalDraft(QuantityGoalDraft("2", "0.5", "km"), existingGoal = old).goal)
        assertNull(validateQuantityGoalDraft(QuantityGoalDraft("2", "0.001", "km"), existingGoal = old).goal)
        assertNull(validateQuantityGoalDraft(QuantityGoalDraft("2", "0.5", "m"), existingGoal = old).goal)
    }

    @Test fun invalidUnitAndAmountErrorsAreIndependent() {
        val result = validateQuantityGoalDraft(QuantityGoalDraft("0", "25", " "))
        assertEquals(QuantityInputError.InvalidAmount, result.targetError)
        assertNull(result.incrementError)
        assertEquals(QuantityInputError.MissingUnit, result.unitError)
        assertNull(result.goal)
        assertNull(validateQuantityGoalDraft(QuantityGoalDraft("1", "1", "x".repeat(41))).goal)
    }
}
