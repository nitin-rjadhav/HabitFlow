package com.ofalvai.habittracker.feature.dashboard.ui.addhabit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ofalvai.habittracker.core.model.QuantityGoalDraft
import com.ofalvai.habittracker.core.model.QuantityInputError
import com.ofalvai.habittracker.core.model.validateQuantityGoalDraft
import com.ofalvai.habittracker.core.ui.theme.PreviewTheme
import com.ofalvai.habittracker.feature.dashboard.R

/** Staged reusable fields. Do not expose Save until atomic habit+goal creation exists. */
@Composable
internal fun QuantityGoalFields(
    draft: QuantityGoalDraft,
    onChange: (QuantityGoalDraft) -> Unit,
    decimalSeparator: Char,
    showErrors: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    unitEditable: Boolean = true
) {
    val validation = validateQuantityGoalDraft(draft, decimalSeparator)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.quantity_goal_heading), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.quantity_goal_help), style = MaterialTheme.typography.bodySmall)
        GoalField(draft.target, { onChange(draft.copy(target = it)) },
            stringResource(R.string.quantity_target), validation.targetError.takeIf { showErrors },
            enabled, KeyboardType.Decimal)
        GoalField(draft.increment, { onChange(draft.copy(increment = it)) },
            stringResource(R.string.quantity_increment), validation.incrementError.takeIf { showErrors },
            enabled, KeyboardType.Decimal)
        GoalField(draft.unit, { onChange(draft.copy(unit = it)) },
            stringResource(R.string.quantity_unit), validation.unitError.takeIf { showErrors },
            enabled && unitEditable, KeyboardType.Text, ImeAction.Done)
    }
}

@Composable
private fun GoalField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    error: QuantityInputError?,
    enabled: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction = ImeAction.Next
) {
    val errorMessage = when (error) {
        QuantityInputError.InvalidAmount -> stringResource(R.string.quantity_error_amount)
        QuantityInputError.ExcessPrecision -> stringResource(R.string.quantity_error_precision)
        QuantityInputError.OutOfRange -> stringResource(R.string.quantity_error_range)
        QuantityInputError.MissingUnit -> stringResource(R.string.quantity_error_unit)
        QuantityInputError.UnitTooLong -> stringResource(R.string.quantity_error_unit_length)
        null -> null
    }
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(),
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = if (errorMessage != null) ({ Text(errorMessage) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction)
    )
}

@Preview
@Composable
private fun QuantityGoalFieldsPreview() {
    PreviewTheme {
        QuantityGoalFields(QuantityGoalDraft("100", "25", "reps"), {}, '.', false)
    }
}
