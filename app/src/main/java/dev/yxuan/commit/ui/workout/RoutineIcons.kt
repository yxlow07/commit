package dev.yxuan.commit.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.yxuan.commit.ui.components.FieldLabel
import dev.yxuan.commit.ui.theme.Commit

/**
 * The icons a routine can have. The key is what is stored (and synced, in `routines.icon`); the Amazfit
 * watch app draws the same keys itself (`watch/tools/make-icons.mjs`), so keep the two lists in step.
 */
object RoutineIcons {
    class Entry(val key: String, val label: String, val image: ImageVector)

    val all: List<Entry> = listOf(
        Entry("dumbbell", "Dumbbell", Icons.Filled.FitnessCenter),
        Entry("push", "Push", Icons.Filled.ArrowUpward),
        Entry("pull", "Pull", Icons.Filled.ArrowDownward),
        Entry("legs", "Legs", Icons.AutoMirrored.Filled.DirectionsWalk),
        Entry("core", "Core", Icons.Filled.GridView),
        Entry("upper", "Upper body", Icons.Filled.Person),
        Entry("run", "Running", Icons.AutoMirrored.Filled.DirectionsRun),
        Entry("bike", "Cycling", Icons.AutoMirrored.Filled.DirectionsBike),
        Entry("swim", "Swimming", Icons.Filled.Pool),
        Entry("stretch", "Stretching", Icons.Filled.SelfImprovement),
        Entry("boxing", "Boxing", Icons.Filled.SportsMma),
        Entry("heart", "Cardio", Icons.Filled.Favorite),
        Entry("bolt", "Intervals", Icons.Filled.Bolt),
        Entry("mountain", "Hiking", Icons.Filled.Terrain),
        Entry("flame", "Burn", Icons.Filled.LocalFireDepartment),
        Entry("timer", "Timed", Icons.Filled.Timer),
        Entry("star", "Star", Icons.Filled.Star),
    )

    fun find(key: String): Entry? = all.firstOrNull { it.key == key }
}

/** "Icon": a wrapped row of tiles; the chosen one is `ink` with `onInk` glyph, the rest `fill`. Tap again to clear. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineIconPicker(selected: String, onChange: (String) -> Unit) {
    val c = Commit.colors
    Column {
        FieldLabel("Icon, shown on your watch")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RoutineIcons.all.forEach { entry ->
                val on = entry.key == selected
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) c.ink else c.fill)
                        .clickable(role = Role.RadioButton) { onChange(if (on) "" else entry.key) }
                        .semantics {
                            contentDescription = entry.label
                            this.selected = on
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(entry.image, contentDescription = null, tint = if (on) c.onInk else c.ink, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}
