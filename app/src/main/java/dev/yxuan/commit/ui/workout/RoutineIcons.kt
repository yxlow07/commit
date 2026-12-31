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
import androidx.compose.material3.Icon
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.yxuan.commit.R
import dev.yxuan.commit.ui.components.FieldLabel
import dev.yxuan.commit.ui.theme.Commit

/**
 * The icons a routine can have. The key is what is stored (and synced, in `routines.icon`). The pictures are the
 * ones the Amazfit watch app draws: `watch/tools/make-icons.mjs` renders one set of shapes for both, into the watch
 * tiles and into `res/drawable-nodpi/routine_icon_<key>.png` here. Add an icon there, then add it to this list.
 */
object RoutineIcons {
    class Entry(val key: String, val label: String, @DrawableRes val image: Int)

    val all: List<Entry> = listOf(
        Entry("dumbbell", "Dumbbell", R.drawable.routine_icon_dumbbell),
        Entry("push", "Push", R.drawable.routine_icon_push),
        Entry("pull", "Pull", R.drawable.routine_icon_pull),
        Entry("legs", "Legs", R.drawable.routine_icon_legs),
        Entry("core", "Core", R.drawable.routine_icon_core),
        Entry("upper", "Upper body", R.drawable.routine_icon_upper),
        Entry("run", "Running", R.drawable.routine_icon_run),
        Entry("bike", "Cycling", R.drawable.routine_icon_bike),
        Entry("swim", "Swimming", R.drawable.routine_icon_swim),
        Entry("stretch", "Stretching", R.drawable.routine_icon_stretch),
        Entry("boxing", "Boxing", R.drawable.routine_icon_boxing),
        Entry("heart", "Cardio", R.drawable.routine_icon_heart),
        Entry("bolt", "Intervals", R.drawable.routine_icon_bolt),
        Entry("mountain", "Hiking", R.drawable.routine_icon_mountain),
        Entry("flame", "Burn", R.drawable.routine_icon_flame),
        Entry("timer", "Timed", R.drawable.routine_icon_timer),
        Entry("star", "Star", R.drawable.routine_icon_star),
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
                    Icon(painterResource(entry.image), contentDescription = null, tint = if (on) c.onInk else c.ink, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}
