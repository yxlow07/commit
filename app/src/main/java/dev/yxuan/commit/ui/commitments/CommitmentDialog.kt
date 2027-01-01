package dev.yxuan.commit.ui.commitments

import androidx.compose.foundation.layout.Spacer
import dev.yxuan.commit.ui.components.Glyph
import dev.yxuan.commit.ui.components.IconTileButton
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.yxuan.commit.data.db.entity.CommitmentEntity
import dev.yxuan.commit.data.db.entity.CommitmentType
import dev.yxuan.commit.ui.common.CommitmentPalette
import dev.yxuan.commit.ui.components.CommitDialog
import dev.yxuan.commit.ui.components.CommitTextField
import dev.yxuan.commit.ui.components.FieldLabel
import dev.yxuan.commit.ui.components.PrimaryButton
import dev.yxuan.commit.ui.components.SegmentedControl
import dev.yxuan.commit.ui.components.TextAction
import dev.yxuan.commit.ui.theme.Commit

/** Switch in the greyscale tokens. */
@Composable
fun CommitSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = Commit.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedTrackColor = c.ink, checkedThumbColor = c.onInk, checkedBorderColor = c.ink,
            uncheckedTrackColor = c.fill, uncheckedThumbColor = c.muted, uncheckedBorderColor = c.track,
        ),
    )
}

/**
 * Create (initial = null) or edit a commitment (F1.1–F1.3): name, type on create, and "Show on
 * widget"; on edit also archive (and, for a workout, adding a routine). Reordering is on Today: hold a commitment and drag it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommitmentDialog(
    initial: CommitmentEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, type: CommitmentType, color: Int, showInWidget: Boolean) -> Unit,
    /** A new commitment of this type only, from the + beside a section heading: the Type picker is left out. */
    fixedType: CommitmentType? = null,
    onArchive: (() -> Unit)? = null,
    /** Workouts only: saves, then asks for a new routine. */
    onAddRoutine: (() -> Unit)? = null,
) {
    val c = Commit.colors
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var color by rememberSaveable { mutableStateOf(initial?.color ?: CommitmentPalette.first()) }
    var type by rememberSaveable { mutableStateOf(initial?.type ?: fixedType ?: CommitmentType.STANDARD) }
    // Until it's touched, a new commitment's switch follows the type picked.
    var widgetChoice by rememberSaveable { mutableStateOf(initial?.showInWidget) }
    val showInWidget = type != CommitmentType.GOAL && (widgetChoice ?: type.onWidgetByDefault) // goals have no widget tab

    CommitDialog(
        title = when (initial?.type ?: type) {
            CommitmentType.COLLECTION -> if (initial == null) "New collection" else "Edit collection"
            CommitmentType.LIST -> if (initial == null) "New list" else "Edit list"
            CommitmentType.GOAL -> if (initial == null) "New goals group" else "Edit goals group"
            CommitmentType.WORKOUT -> if (initial == null) "New workout" else "Edit workout"
            CommitmentType.STANDARD -> if (initial == null) "New commitment" else "Edit commitment"
        },
        onDismiss = onDismiss,
        actions = {
            // Archive bottom left, like the trash in the todo and exercise editors.
            onArchive?.let {
                IconTileButton(Glyph.Archive, onClick = it, contentDescription = "Archive ${initial?.name ?: "commitment"}")
                Spacer(Modifier.weight(1f))
            }
            TextAction("Cancel", onClick = onDismiss)
            PrimaryButton(
                if (initial != null) "Save" else when (type) {
                    CommitmentType.COLLECTION -> "Add collection"
                    CommitmentType.LIST -> "Add list"
                    CommitmentType.GOAL -> "Add goals"
                    CommitmentType.WORKOUT -> "Add workout"
                    CommitmentType.STANDARD -> "Add commitment"
                },
                onClick = { onSave(name, type, color, showInWidget) },
                enabled = name.isNotBlank(),
            )
        },
    ) {
        CommitTextField(
            value = name,
            onValueChange = { name = it },
            label = "Name",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        if (initial == null && fixedType == null) {
            Column {
                FieldLabel("Type")
                SegmentedControl(CommitmentType.entries, type, { type = it }, label = { when (it) { CommitmentType.STANDARD -> "Todos"; CommitmentType.WORKOUT -> "Workout"; CommitmentType.COLLECTION -> "Collection"; CommitmentType.LIST -> "List"; CommitmentType.GOAL -> "Goals" } }, scrollable = true)
            }
        }
        if (type != CommitmentType.GOAL) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Show on widget", style = Commit.type.body, color = c.ink, modifier = Modifier.weight(1f))
            CommitSwitch(showInWidget, { widgetChoice = it })
        }
        if (onAddRoutine != null) {
            TextAction("Add routine", modifier = Modifier.offset(x = (-12).dp), enabled = name.isNotBlank(), onClick = {
                onSave(name, type, color, showInWidget)
                onAddRoutine()
            })
        }
        Column {
            FieldLabel("Colour")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CommitmentPalette.forEachIndexed { i, swatch ->
                    val on = swatch == color
                    Box(
                        Modifier
                            .size(44.dp)
                            .clickable(role = Role.RadioButton) { color = swatch }
                            .semantics { contentDescription = "Colour ${i + 1}"; selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(if (on) 28.dp else 22.dp)
                                .background(Color(swatch), CircleShape)
                                .then(if (on) Modifier.border(2.dp, c.ink, CircleShape) else Modifier)
                        )
                    }
                }
            }
        }
        if (initial != null && initial.type == CommitmentType.STANDARD) {
            Text("To reorder, drag a commitment's handle on Today.", style = Commit.type.meta, color = c.muted)
        }
    }
}
