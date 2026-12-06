package dev.yxuan.commit.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import dev.yxuan.commit.MainActivity
import dev.yxuan.commit.R
import dev.yxuan.commit.data.db.dao.CollectionWidgetItem
import dev.yxuan.commit.data.db.entity.CommitmentEntity
import dev.yxuan.commit.data.db.entity.ListItemEntity
import dev.yxuan.commit.quickadd.QuickEntryActivity

/** A widget's views travel to the launcher in one size-limited parcel; the footer still counts the rest. */
private const val MAX_SCROLL_ROWS = 40

/** A tickable line on a list or collection tab: no due date, unlike a todo row. */
internal data class WidgetEntry(val id: String, val title: String, val second: String?, val done: Boolean)

/**
 * The entries still to do, in order, with the ones ticked on this tab put back at the position they
 * were in, so a ticked row stays put (and can be unticked) until the tab changes.
 */
internal fun shownEntries(entries: List<WidgetEntry>, ticked: Map<String, Int>): List<WidgetEntry> {
    val result = entries.filter { !it.done && it.id !in ticked }.toMutableList()
    entries.filter { it.done && it.id in ticked }
        .sortedBy { ticked.getValue(it.id) }
        .forEach { result.add(ticked.getValue(it.id).coerceIn(0, result.size), it) }
    return result
}

/** A list's tab: its open entries, each with its place or first line of description. */
@Composable
internal fun ListArea(commitment: CommitmentEntity, items: List<ListItemEntity>, ticked: Map<String, Int>) {
    val entries = items.map { item ->
        val second = item.locationName ?: item.description?.lineSequence()?.firstOrNull { it.isNotBlank() }
        WidgetEntry(item.id, item.title, second, item.doneAt != null)
    }
    val open = entries.count { !it.done }
    val openList = actionStartActivity<MainActivity>(actionParametersOf(OpenListParam to commitment.id))
    val add = actionStartActivity<QuickEntryActivity>(actionParametersOf(CommitmentIdParam to commitment.id))
    EntryArea(
        entries = shownEntries(entries, ticked),
        empty = "Nothing left on ${commitment.name}.",
        summary = if (open == 0) "All ticked off" else "$open to go",
        addLabel = "Add to ${commitment.name}",
        onOpen = openList,
        onAdd = add,
        toggle = { entry, row -> actionRunCallback<ToggleListItemAction>(actionParametersOf(EntryIdParam to entry.id, DoneParam to !entry.done, RowParam to row)) },
    )
}

/** A collection's tab: what is still to find, with the group it belongs to, and how far along it is. */
@Composable
internal fun CollectionArea(commitment: CommitmentEntity, items: List<CollectionWidgetItem>, ticked: Map<String, Int>) {
    val entries = items.map { WidgetEntry(it.id, it.name?.takeIf(String::isNotBlank) ?: "Unnamed item", it.groupName, it.collected) }
    val collected = entries.count { it.done }
    EntryArea(
        entries = shownEntries(entries, ticked),
        empty = if (entries.isEmpty()) "Nothing in ${commitment.name} yet." else "All collected.",
        summary = "$collected of ${entries.size} collected",
        addLabel = "Add to ${commitment.name}",
        onOpen = actionStartActivity<MainActivity>(actionParametersOf(OpenCollectionParam to commitment.id)),
        onAdd = actionStartActivity<QuickEntryActivity>(actionParametersOf(CommitmentIdParam to commitment.id)),
        toggle = { entry, row -> actionRunCallback<ToggleCollectionItemAction>(actionParametersOf(EntryIdParam to entry.id, DoneParam to !entry.done, RowParam to row)) },
    )
}

/** Rows and a footer (count, and + for a new entry; a row opens the app), fitting rows the way the todo tabs do. */
@Composable
private fun EntryArea(
    entries: List<WidgetEntry>,
    empty: String,
    summary: String,
    addLabel: String,
    onOpen: Action,
    onAdd: Action,
    toggle: (WidgetEntry, Int) -> Action,
) {
    val c = LocalWidgetColors.current
    val size = LocalSize.current
    val small = size.height < MEDIUM.height || size.width < MEDIUM.width
    val large = !small && size.height >= LARGE.height
    // Rows that fit between the tabs (~60 dp) and the footer (44 dp), inside 30 dp of padding.
    val fit = ((size.height - 30.dp - 60.dp - 44.dp) / 52.dp).toInt().coerceIn(1, MAX_ROW_CHILDREN)
    val maxRows = if (small) minOf(2, fit) else minOf(4, fit)

    Column(GlanceModifier.fillMaxSize()) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
            when {
                entries.isEmpty() -> Text(empty, style = TextStyle(color = c.textStrong, fontSize = 15.sp), modifier = GlanceModifier.padding(top = 8.dp, end = 14.dp))
                large && entries.size > fit -> LazyColumn(GlanceModifier.fillMaxSize()) {
                    items(entries.take(MAX_SCROLL_ROWS).withIndex().toList(), itemId = { it.value.id.hashCode().toLong() }) { (i, e) -> EntryRow(e, onOpen, toggle(e, i)) }
                }
                else -> Column(GlanceModifier.fillMaxWidth()) { entries.take(if (large) fit else maxRows).forEachIndexed { i, e -> EntryRow(e, onOpen, toggle(e, i)) } }
            }
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!small) Text(summary, style = TextStyle(color = c.muted, fontSize = 13.sp))
            Spacer(GlanceModifier.defaultWeight())
            AddButton(onAdd, addLabel)
        }
    }
}

/** Title and second line (tap to open in the app), checkbox on the right. */
@Composable
private fun EntryRow(entry: WidgetEntry, onOpen: Action, onToggle: Action) {
    val c = LocalWidgetColors.current
    Row(GlanceModifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight().clickable(onOpen)) {
            Text(
                entry.title, maxLines = 1,
                style = TextStyle(color = if (entry.done) c.muted else c.ink, fontSize = 16.sp, textDecoration = if (entry.done) TextDecoration.LineThrough else TextDecoration.None),
            )
            entry.second?.let { Text(it, maxLines = 1, style = TextStyle(color = c.muted, fontSize = 13.sp)) }
        }
        Spacer(GlanceModifier.width(8.dp))
        Box(
            GlanceModifier.size(44.dp).clickable(onToggle)
                .semantics { contentDescription = (if (entry.done) "Mark not done: " else "Mark done: ") + entry.title },
            contentAlignment = Alignment.Center,
        ) {
            if (entry.done) {
                Box(GlanceModifier.size(22.dp).cornerRadius(11.dp).background(c.ink), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.widget_tick), contentDescription = null, colorFilter = ColorFilter.tint(c.onInk), modifier = GlanceModifier.size(12.dp))
                }
            } else {
                Image(ImageProvider(R.drawable.widget_ring), contentDescription = null, colorFilter = ColorFilter.tint(c.ink), modifier = GlanceModifier.size(22.dp))
            }
        }
    }
}
