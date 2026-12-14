package com.ofalvai.habittracker.core.model

import java.math.BigDecimal

/** UI text is not a persisted amount. Convert exactly, without rounding. */
data class QuantityGoalDraft(val target: String = "", val increment: String = "", val unit: String = "")

enum class QuantityInputError { InvalidAmount, ExcessPrecision, OutOfRange, MissingUnit, UnitTooLong }

data class QuantityGoalValidation(
    val goal: QuantityGoal?,
    val targetError: QuantityInputError?,
    val incrementError: QuantityInputError?,
    val unitError: QuantityInputError?
)

/**
 * New habits infer a common scale from the two inputs. Existing goals retain
 * their recorded scale and unit; changing either requires a separate policy.
 * Accept a locale decimal separator, but not ambiguous grouping or exponents.
 */
fun validateQuantityGoalDraft(
    draft: QuantityGoalDraft,
    decimalSeparator: Char = '.',
    existingGoal: QuantityGoal? = null
): QuantityGoalValidation {
    require(decimalSeparator == '.' || decimalSeparator == ',')
    fun parse(input: String): Pair<BigDecimal?, QuantityInputError?> {
        val text = input.trim()
        if (text.length > 64) return null to QuantityInputError.OutOfRange
        val normalized = text.replace(decimalSeparator, '.')
        if ((decimalSeparator != '.' && '.' in text) ||
            !Regex("[0-9]+(?:\\.[0-9]+)?").matches(normalized)) {
            return null to QuantityInputError.InvalidAmount
        }
        val number = BigDecimal(normalized).stripTrailingZeros()
        if (number.signum() <= 0) return null to QuantityInputError.InvalidAmount
        if (number.scale() > (existingGoal?.scale ?: 3)) return null to QuantityInputError.ExcessPrecision
        return number to null
    }
    val (target, targetParseError) = parse(draft.target)
    val (increment, incrementParseError) = parse(draft.increment)
    val unit = draft.unit.trim()
    val unitError = when {
        unit.isEmpty() -> QuantityInputError.MissingUnit
        unit.length > 40 || unit.any { it.isISOControl() } -> QuantityInputError.UnitTooLong
        existingGoal != null && existingGoal.unit != unit -> QuantityInputError.InvalidAmount
        else -> null
    }
    val scale = existingGoal?.scale ?: maxOf(0, target?.scale() ?: 0, increment?.scale() ?: 0)
    fun encode(value: BigDecimal?): Long? = try {
        value?.movePointRight(scale)?.longValueExact()
    } catch (_: ArithmeticException) { null }
    val targetValue = encode(target)
    val incrementValue = encode(increment)
    val targetError = targetParseError ?: if (targetValue == null) QuantityInputError.OutOfRange else null
    val incrementError = incrementParseError ?: if (incrementValue == null) QuantityInputError.OutOfRange else null
    val goal = if (targetError == null && incrementError == null && unitError == null)
        QuantityGoal(requireNotNull(targetValue), requireNotNull(incrementValue), unit, scale) else null
    return QuantityGoalValidation(goal, targetError, incrementError, unitError)
}

fun formatQuantityAmount(value: Long, scale: Int, decimalSeparator: Char = '.'): String {
    require(scale in 0..3)
    require(decimalSeparator == '.' || decimalSeparator == ',')
    return BigDecimal.valueOf(value, scale).stripTrailingZeros().toPlainString().replace('.', decimalSeparator)
}
