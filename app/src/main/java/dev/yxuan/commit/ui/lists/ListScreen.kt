package dev.yxuan.commit.ui.lists

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.toRoute
import dev.yxuan.commit.data.db.entity.CommitmentEntity
import dev.yxuan.commit.data.db.entity.ListItemEntity
import dev.yxuan.commit.data.repo.CommitmentRepository
import dev.yxuan.commit.data.repo.ListRepository
import dev.yxuan.commit.domain.Place
import dev.yxuan.commit.ui.AppViewModelFactory
import dev.yxuan.commit.ui.ListRoute
import dev.yxuan.commit.ui.commitments.CommitmentDialog
import dev.yxuan.commit.ui.components.CommitCheckbox
import dev.yxuan.commit.ui.components.CommitDialog
import dev.yxuan.commit.ui.components.CommitTextField
import dev.yxuan.commit.ui.components.DeleteIconButton
import dev.yxuan.commit.ui.components.Glyph
import dev.yxuan.commit.ui.components.IconAction
import dev.yxuan.commit.ui.components.PrimaryButton
import dev.yxuan.commit.ui.components.PrimaryRoundButton
import dev.yxuan.commit.ui.components.PushedTopBar
import dev.yxuan.commit.ui.components.RichTextField
import dev.yxuan.commit.ui.components.ScreenTitle
import dev.yxuan.commit.ui.components.TextAction
import dev.yxuan.commit.ui.components.TextTabs
import dev.yxuan.commit.ui.components.rememberReorderState
import dev.yxuan.commit.ui.components.reorderDrag
import dev.yxuan.commit.ui.components.reorderLift
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.Space
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ListViewModel(
    savedStateHandle: SavedStateHandle,
    private val commitments: CommitmentRepository,
    private val repo: ListRepository,
) : ViewModel() {
    val id: String = savedStateHandle.toRoute<ListRoute>().id

    val commitment: StateFlow<CommitmentEntity?> =
        commitments.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until loaded. */
    val items: StateFlow<List<ListItemEntity>?> =
        repo.observeItems(id).map<List<ListItemEntity>, List<ListItemEntity>?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(itemId: String?, title: String, description: String, place: Place?) = launch { repo.save(itemId, id, title, description, place) }
    fun setDone(itemId: String, done: Boolean) = launch { repo.setDone(itemId, done) }
    fun delete(itemId: String) = launch { repo.delete(itemId) }
    fun reorder(ids: List<String>) = launch { repo.reorder(id, ids) }
    fun update(name: String, color: Int, showInWidget: Boolean) = launch { commitments.update(id, name, color, showInWidget) }
    fun archive() = launch { commitments.archive(id) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

internal val ListItemEntity.place: Place?
    get() = locationName?.let { Place(it, locationAddress, locationLat, locationLng) }

/**
 * A list (commitment type LIST): shopping, places to go, a bucket list. Rows like todos, without
 * any dates; ticked ones move to Done. Tap a row to edit it, tap its place to open Google Maps,
 * hold and drag to reorder.
 */
@Composable
fun ListScreen(onBack: () -> Unit, viewModel: ListViewModel = viewModel(factory = AppViewModelFactory)) {
    val commitment by viewModel.commitment.collectAsStateWithLifecycle()
    val loaded by viewModel.items.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editingList by remember { mutableStateOf(false) }
    // The entry being edited: null for none, NEW for a new one.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val c = Commit.colors
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)

    LaunchedEffect(commitment?.archived) {
        if (commitment?.archived == true) onBack()
    }

    val all = loaded.orEmpty()
    val open = all.filter { it.doneAt == null }
    val done = all.filter { it.doneAt != null }.sortedByDescending { it.doneAt }
    SideEffect { reorder.sync(open.map { it.id }) }
    val byId = open.associateBy { it.id }
    val shownOpen = reorder.order.mapNotNull { byId[it] }.takeIf { it.size == open.size } ?: open
    val openIds = shownOpen.map { it.id }
    val name = commitment?.name ?: ""
    val accent = commitment?.let { Color(it.color) } ?: c.muted
    val save: (List<String>) -> Unit = { viewModel.reorder(it) }

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 120.dp)) {
            item(key = "header") {
                PushedTopBar(onBack = onBack, backLabel = "Back to Groups") {
                    IconAction(Glyph.Pencil, "Edit $name", onClick = { editingList = true })
                }
                Column(Modifier.padding(horizontal = Space.screenSide).padding(top = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    ScreenTitle(name)
                    val subtitle = when {
                        loaded == null -> ""
                        all.isEmpty() -> "Nothing on it yet"
                        open.isEmpty() -> "All ticked off"
                        done.isEmpty() -> "${open.size} on the list"
                        else -> "${open.size} to go, ${done.size} done"
                    }
                    Text(subtitle, style = Commit.type.meta, color = c.muted)
                }
                TextTabs(listOf("Open", "Done"), tab, { tab = it }, dash = true, modifier = Modifier.padding(horizontal = Space.screenSide).padding(top = Space.l))
                Spacer(Modifier.height(Space.s))
            }
            val shown = if (tab == 0) shownOpen else done
            if (loaded != null && shown.isEmpty()) {
                item(key = "empty") {
                    Text(
                        if (tab == 1) "Nothing ticked off yet." else if (all.isEmpty()) "Add the first thing with +." else "Everything's ticked off.",
                        style = Commit.type.body, color = c.textStrong,
                        modifier = Modifier.padding(horizontal = Space.screenSide, vertical = Space.s),
                    )
                }
            }
            items(shown, key = { it.id }) { item ->
                fun moved(delta: Int): List<String>? {
                    val from = openIds.indexOf(item.id)
                    val to = from + delta
                    if (from < 0 || to !in openIds.indices) return null
                    return openIds.toMutableList().apply { add(to, removeAt(from)) }
                }
                ListRow(
                    item = item,
                    accent = accent,
                    onToggle = { viewModel.setDone(item.id, it) },
                    onClick = { editing = item.id },
                    modifier = Modifier
                        .then(if (reorder.dragging == item.id) Modifier else Modifier.animateItem())
                        .then(
                            if (tab != 0) Modifier else Modifier
                                .reorderLift(reorder, item.id)
                                .reorderDrag(reorder, item.id, openIds, save)
                                .semantics {
                                    customActions = listOfNotNull(
                                        moved(-1)?.let { ids -> CustomAccessibilityAction("Move up") { save(ids); true } },
                                        moved(1)?.let { ids -> CustomAccessibilityAction("Move down") { save(ids); true } },
                                    )
                                },
                        )
                        .padding(horizontal = Space.screenSide),
                )
            }
        }
        if (commitment != null) {
            PrimaryRoundButton(
                contentDescription = "Add to $name",
                onClick = { editing = NEW },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = Space.screenSide, bottom = Space.xxl),
            )
        }
    }

    editing?.let { id ->
        val item = if (id == NEW) null else all.firstOrNull { it.id == id }
        if (id == NEW || item != null) {
            ListItemDialog(
                item = item,
                // Where a new pin starts looking: the latest place already on this list.
                nearby = all.filter { it.locationLat != null }.maxByOrNull { it.updatedAt }?.place,
                onDismiss = { editing = null },
                onSave = { title, description, place -> viewModel.save(item?.id, title, description, place); editing = null },
                onDelete = item?.let { { viewModel.delete(it.id); editing = null } },
            )
        }
    }

    if (editingList && commitment != null) {
        CommitmentDialog(
            initial = commitment,
            onDismiss = { editingList = false },
            onSave = { n, _, color, show -> viewModel.update(n, color, show); editingList = false },
            onArchive = { viewModel.archive(); editingList = false },
        )
    }
}

private const val NEW = "new"

/** Title, the place under it (a link to Google Maps), and the tick on the right. */
@Composable
private fun ListRow(item: ListItemEntity, accent: Color, onToggle: (Boolean) -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Commit.colors
    val t = Commit.type
    val context = LocalContext.current
    val done = item.doneAt != null
    Row(modifier.fillMaxWidth().heightIn(min = Space.rowApp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).heightIn(min = Space.rowApp).clickable(onClick = onClick).padding(vertical = 6.dp), verticalArrangement = Arrangement.Center) {
            Text(
                item.title, style = t.body, color = if (done) c.muted else c.ink,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            item.place?.let { place -> PlaceLink(place.name, lerp(c.muted, accent, 0.35f)) { openInMaps(context, place) } }
        }
        CommitCheckbox(done, onToggle, item.title, Modifier.offset(x = 10.dp))
    }
}

/**
 * The place under a title. Compose would pad a link this small out to a 48 dp touch target, which
 * reaches up over the title and opens Maps when you meant to edit, so it keeps to its own bounds.
 */
@Composable
private fun PlaceLink(name: String, color: Color, onClick: () -> Unit) {
    val base = LocalViewConfiguration.current
    val exact = remember(base) {
        object : ViewConfiguration by base {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides exact) {
        Text(
            name, style = Commit.type.meta, color = color,
            textDecoration = TextDecoration.Underline, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClickLabel = "Open in Google Maps", onClick = onClick).padding(vertical = 8.dp),
        )
    }
}

/** Add or edit a list entry: title, place and description. Also the widget's + popup. */
@Composable
internal fun ListItemDialog(
    item: ListItemEntity?,
    nearby: Place?,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, place: Place?) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var title by rememberSaveable { mutableStateOf(item?.title ?: "") }
    var description by rememberSaveable { mutableStateOf(item?.description ?: "") }
    // Kept as its parts so it survives rotation.
    var placeName by rememberSaveable { mutableStateOf(item?.locationName) }
    var address by rememberSaveable { mutableStateOf(item?.locationAddress) }
    var lat by rememberSaveable { mutableStateOf(item?.locationLat) }
    var lng by rememberSaveable { mutableStateOf(item?.locationLng) }
    val place = placeName?.let { Place(it, address, lat, lng) }

    CommitDialog(
        title = if (item == null) "New item" else "Edit item",
        onDismiss = onDismiss,
        actions = {
            onDelete?.let {
                DeleteIconButton(it, "Delete ${item?.title}")
                Spacer(Modifier.weight(1f))
            }
            TextAction("Cancel", onClick = onDismiss)
            PrimaryButton(if (item == null) "Add" else "Save", onClick = { onSave(title, description, place) }, enabled = title.isNotBlank())
        },
    ) {
        CommitTextField(
            value = title, onValueChange = { title = it }, label = "Title",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        LocationField(place, { p -> placeName = p?.name; address = p?.address; lat = p?.lat; lng = p?.lng }, nearby = nearby)
        RichTextField(value = description, onValueChange = { description = it }, label = "Description", placeholder = "Optional")
    }
}
