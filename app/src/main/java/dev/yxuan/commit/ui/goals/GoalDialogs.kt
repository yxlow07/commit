package dev.yxuan.commit.ui.goals

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.data.db.entity.GoalPeriod
import dev.yxuan.commit.domain.Goals
import dev.yxuan.commit.ui.components.CommitDialog
import dev.yxuan.commit.ui.components.CommitTextField
import dev.yxuan.commit.ui.components.DeleteIconButton
import dev.yxuan.commit.ui.components.FieldLabel
import dev.yxuan.commit.ui.components.PrimaryButton
import dev.yxuan.commit.ui.components.RichTextField
import dev.yxuan.commit.ui.components.SegmentedControl
import dev.yxuan.commit.ui.components.TextAction

private enum class GoalKind { REPEATS, ONCE, TOTAL, BEST }

/** The "Resets" choice of a number goal. */
private enum class ResetChoice(val period: GoalPeriod?) { NEVER(null), WEEKLY(GoalPeriod.WEEKLY), MONTHLY(GoalPeriod.MONTHLY) }

/**
 * Add or edit a goal: title, description and how it is tracked. Repeats (once a week, once a month, or some days
 * after it was last done), One-off (done once, like meeting someone), Total (amounts add up: push-ups, wins) or Best (the highest value counts, or the lowest if lower is better: bench kg, a 5k time).
 * Total and Best can reset every week or month (save 300 a month): each period then starts from zero and is kept as history.
 * Total and Best take a unit and an optional target.
 */
@Composable
internal fun GoalDialog(
    goal: GoalEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, mode: GoalMode, repeatDays: Int?, unit: String?, target: Double?, period: String?) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var title by rememberSaveable { mutableStateOf(goal?.title ?: "") }
    var description by rememberSaveable { mutableStateOf(goal?.description ?: "") }
    var kind by rememberSaveable {
        mutableStateOf(
            when (goal?.mode) {
                GoalMode.ONCE -> GoalKind.ONCE
                GoalMode.TOTAL -> GoalKind.TOTAL
                GoalMode.BEST, GoalMode.LOWEST -> GoalKind.BEST
                else -> GoalKind.REPEATS
            }
        )
    }
    var reset by rememberSaveable { mutableStateOf(ResetChoice.entries.firstOrNull { it.period == goal?.resets } ?: ResetChoice.NEVER) }
    var lowerBetter by rememberSaveable { mutableStateOf(goal?.mode == GoalMode.LOWEST) }
    var repeat by rememberSaveable { mutableStateOf(goal?.mode?.takeIf { it.repeats } ?: GoalMode.WEEKLY) }
    var days by rememberSaveable { mutableStateOf((goal?.repeatDays ?: 3).toString()) }
    var unit by rememberSaveable { mutableStateOf(goal?.unit ?: "") }
    var target by rememberSaveable { mutableStateOf(goal?.target?.let { Goals.amount(it) } ?: "") }

    val mode = when (kind) {
        GoalKind.REPEATS -> repeat
        GoalKind.ONCE -> GoalMode.ONCE
        GoalKind.TOTAL -> GoalMode.TOTAL
        GoalKind.BEST -> if (lowerBetter) GoalMode.LOWEST else GoalMode.BEST
    }
    val daysValue = days.trim().toIntOrNull()?.takeIf { it >= 1 }
    val targetValue = Goals.parseAmount(target)?.takeIf { it > 0 }
    val valid = title.isNotBlank() && (mode != GoalMode.INTERVAL || daysValue != null) && (target.isBlank() || targetValue != null)

    CommitDialog(
        title = if (goal == null) "New goal" else "Edit goal",
        onDismiss = onDismiss,
        actions = {
            onDelete?.let {
                DeleteIconButton(it, "Delete ${goal?.title}")
                Spacer(Modifier.weight(1f))
            }
            TextAction("Cancel", onClick = onDismiss)
            PrimaryButton(
                if (goal == null) "Add" else "Save",
                onClick = { onSave(title, description, mode, daysValue, unit, targetValue, reset.period?.key) },
                enabled = valid,
            )
        },
    ) {
        CommitTextField(
            value = title, onValueChange = { title = it }, label = "Title",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Column {
            FieldLabel("Track it as")
            SegmentedControl(
                GoalKind.entries, kind, { kind = it },
                label = { when (it) { GoalKind.REPEATS -> "Repeats"; GoalKind.ONCE -> "One-off"; GoalKind.TOTAL -> "Total"; GoalKind.BEST -> "Best" } },
            )
        }
        when (kind) {
            GoalKind.REPEATS -> {
                Column {
                    FieldLabel("Repeat")
                    SegmentedControl(
                        listOf(GoalMode.WEEKLY, GoalMode.MONTHLY, GoalMode.INTERVAL), repeat, { repeat = it },
                        label = { when (it) { GoalMode.WEEKLY -> "Weekly"; GoalMode.MONTHLY -> "Monthly"; else -> "After days" } },
                    )
                }
                if (repeat == GoalMode.INTERVAL) {
                    CommitTextField(
                        value = days, onValueChange = { days = it.filter(Char::isDigit).take(3) }, label = "Days after it's done",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }
            GoalKind.ONCE -> Unit
            else -> {
                if (kind == GoalKind.BEST) {
                    Column {
                        FieldLabel("Better is")
                        SegmentedControl(listOf(false, true), lowerBetter, { lowerBetter = it }, label = { if (it) "Lower" else "Higher" })
                    }
                }
                Column {
                    FieldLabel("Resets")
                    SegmentedControl(ResetChoice.entries, reset, { reset = it }, label = { when (it) { ResetChoice.NEVER -> "Never"; ResetChoice.WEEKLY -> "Weekly"; ResetChoice.MONTHLY -> "Monthly" } })
                }
                Row(Modifier.fillMaxWidth()) {
                    CommitTextField(
                        value = target, onValueChange = { target = it }, label = "Target", placeholder = "Optional",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.weight(0.08f))
                    CommitTextField(
                        value = unit, onValueChange = { unit = it }, label = "Unit", placeholder = if (kind == GoalKind.BEST) (if (lowerBetter) "min" else "kg") else "reps",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        RichTextField(value = description, onValueChange = { description = it }, label = "Description", placeholder = "Optional")
    }
}

/**
 * The dialog for one entry: "Done" for a repeating goal (just remarks), "Log" for a total or a best (an amount too).
 * With [onDelete] it edits an existing entry. [initialAmount] is what the amount box starts with.
 */
@Composable
internal fun GoalEntryDialog(
    title: String,
    numeric: Boolean,
    unit: String?,
    initialAmount: String,
    initialRemarks: String,
    confirm: String,
    onDismiss: () -> Unit,
    onSave: (amount: Double?, remarks: String) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var amount by rememberSaveable { mutableStateOf(initialAmount) }
    var remarks by rememberSaveable { mutableStateOf(initialRemarks) }
    val parsed = Goals.parseAmount(amount)?.takeIf { it > 0 }

    CommitDialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            onDelete?.let {
                DeleteIconButton(it, "Delete this entry")
                Spacer(Modifier.weight(1f))
            }
            TextAction("Cancel", onClick = onDismiss)
            PrimaryButton(confirm, onClick = { onSave(if (numeric) parsed else null, remarks) }, enabled = !numeric || parsed != null)
        },
    ) {
        if (numeric) {
            CommitTextField(
                value = amount, onValueChange = { amount = it }, label = if (unit.isNullOrBlank()) "Amount" else "Amount ($unit)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
        CommitTextField(
            value = remarks, onValueChange = { remarks = it }, label = "Remarks", placeholder = "Optional", singleLine = false,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}
