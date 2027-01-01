package dev.yxuan.commit.ui.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.toRoute
import dev.yxuan.commit.data.db.entity.CommitmentEntity
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.entity.GoalPeriod
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.data.repo.CommitmentRepository
import dev.yxuan.commit.data.repo.GoalRepository
import dev.yxuan.commit.domain.GoalStatus
import dev.yxuan.commit.domain.Goals
import dev.yxuan.commit.ui.AppViewModelFactory
import dev.yxuan.commit.ui.GoalDetailRoute
import dev.yxuan.commit.ui.components.Glyph
import dev.yxuan.commit.ui.components.IconAction
import dev.yxuan.commit.ui.components.PrimaryRoundButton
import dev.yxuan.commit.ui.components.PushedTopBar
import dev.yxuan.commit.ui.components.ScreenTitle
import dev.yxuan.commit.ui.components.SectionHeading
import dev.yxuan.commit.ui.format.GoalLabels
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.Space
import dev.yxuan.commit.ui.theme.tnum
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GoalDetailViewModel(
    savedStateHandle: SavedStateHandle,
    commitments: CommitmentRepository,
    private val repo: GoalRepository,
) : ViewModel() {
    val id: String = savedStateHandle.toRoute<GoalDetailRoute>().id

    /** Null until loaded, and again once the goal is deleted. */
    val goal: StateFlow<GoalEntity?> = repo.observeGoal(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The group the goal belongs to, for its colour and the back label. */
    val group: StateFlow<CommitmentEntity?> = goal
        .flatMapLatest { g -> if (g == null) flowOf(null) else commitments.observe(g.commitmentId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Every entry, newest first. */
    val entries: StateFlow<List<GoalEntryEntity>?> =
        repo.observeGoalEntries(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(commitmentId: String, title: String, description: String, mode: GoalMode, repeatDays: Int?, unit: String?, target: Double?, period: String?) =
        launch { repo.save(id, commitmentId, title, description, mode, repeatDays, unit, target, period) }

    fun log(amount: Double?, remarks: String) = launch { repo.log(id, amount, remarks) }
    fun editEntry(entryId: String, amount: Double?, remarks: String) = launch { repo.editEntry(entryId, amount, remarks) }
    fun deleteEntry(entryId: String) = launch { repo.deleteEntry(entryId) }
    fun delete() = launch { repo.delete(id) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/**
 * One goal: its title and where it stands, the description, then everything logged on it as a timeline, newest first,
 * each entry with its date, the amount for a number goal, and the remark. Tap an entry to edit or delete it; the pencil
 * edits the goal; the button at the bottom logs or ticks it.
 */
@Composable
fun GoalDetailScreen(onBack: () -> Unit, viewModel: GoalDetailViewModel = viewModel(factory = AppViewModelFactory)) {
    val goal by viewModel.goal.collectAsStateWithLifecycle()
    val group by viewModel.group.collectAsStateWithLifecycle()
    val loaded by viewModel.entries.collectAsStateWithLifecycle()
    var seen by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf(false) }
    var editingEntry by rememberSaveable { mutableStateOf<String?>(null) }
    val c = Commit.colors
    val clock = remember { Clock.systemDefaultZone() }
    val zone = clock.zone
    val today = LocalDate.now(clock)

    // Deleting the goal (or its group being archived away) leaves the page.
    LaunchedEffect(goal) {
        if (goal != null) seen = true else if (seen) onBack()
    }

    val g = goal
    val entries = loaded.orEmpty()
    val accent = group?.let { Color(it.color) } ?: c.muted

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item(key = "header") {
                PushedTopBar(onBack = onBack, backLabel = group?.name?.let { "Back to $it" } ?: "Back") {
                    if (g != null) IconAction(Glyph.Pencil, "Edit ${g.title}", onClick = { editingGoal = true })
                }
                if (g != null) {
                    Column(
                        Modifier.padding(horizontal = Space.screenSide).padding(top = Space.l),
                        verticalArrangement = Arrangement.spacedBy(Space.xs),
                    ) {
                        ScreenTitle(g.title)
                        Text(statusLine(g, entries, today, zone), style = Commit.type.meta, color = c.muted)
                        if (!g.description.isNullOrBlank()) {
                            Text(g.description, style = Commit.type.body, color = c.textStrong, modifier = Modifier.padding(top = Space.s))
                        }
                        if (g.mode.isNumeric) {
                            Goals.progress(g, entries, today, zone).fraction?.let { ProgressBar(it, accent, Modifier.padding(top = Space.m)) }
                        }
                    }
                }
            }
            if (g != null) {
                val resets = g.resets
                val past = if (resets != null) Goals.pastPeriods(g, entries, today, zone) else emptyList()
                if (resets != null && past.isNotEmpty()) {
                    item(key = "periods-heading") {
                        SectionHeading(
                            if (resets == GoalPeriod.MONTHLY) "Past months" else "Past weeks",
                            Modifier.padding(horizontal = Space.screenSide).padding(top = Space.xxl, bottom = Space.s),
                        )
                    }
                    items(past, key = { "period-" + it.start }) { result ->
                        PeriodRow(
                            label = GoalLabels.period(resets, result.start, today),
                            value = if (result.logged) GoalLabels.progress(g, result.progress) else "Nothing logged",
                            reached = result.progress.achieved,
                            accent = accent,
                        )
                    }
                }
                item(key = "timeline-heading") {
                    SectionHeading("Timeline", Modifier.padding(horizontal = Space.screenSide).padding(top = Space.xxl, bottom = Space.s))
                }
            }
            if (g != null && loaded != null && entries.isEmpty()) {
                item(key = "empty") {
                    Text(
                        if (g.mode.isNumeric) "Nothing logged yet. Tap + to log the first entry." else "Not done yet. Tap + when you do it.",
                        style = Commit.type.body, color = c.textStrong,
                        modifier = Modifier.padding(horizontal = Space.screenSide, vertical = Space.s),
                    )
                }
            }
            if (g != null) {
                itemsIndexed(entries, key = { _, e -> e.id }) { index, entry ->
                    TimelineRow(
                        whenText = GoalLabels.whenText(entry.doneAt, today, zone),
                        amount = GoalLabels.entry(g.mode, entry.amount, g.unit),
                        remarks = entry.remarks,
                        accent = accent,
                        first = index == 0,
                        last = index == entries.lastIndex,
                        onClick = { editingEntry = entry.id },
                        modifier = Modifier.padding(horizontal = Space.screenSide),
                    )
                }
            }
        }
        if (g != null) {
            PrimaryRoundButton(
                contentDescription = if (g.mode.isNumeric) "Log ${g.title}" else "Mark ${g.title} done",
                onClick = { logging = true },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = Space.screenSide, bottom = Space.xxl),
            )
        }
    }

    if (g != null && logging) {
        val progress = if (g.mode.isNumeric) Goals.progress(g, entries, today, zone) else null
        GoalEntryDialog(
            title = if (g.mode.isNumeric) "Log ${g.title}" else "Done: ${g.title}",
            numeric = g.mode.isNumeric,
            unit = g.unit,
            initialAmount = when {
                g.mode == GoalMode.TOTAL -> "1"
                g.mode.keepsBest && progress != null && progress.value > 0 -> Goals.amount(progress.value)
                else -> ""
            },
            initialRemarks = "",
            confirm = if (g.mode.isNumeric) "Log" else "Done",
            onDismiss = { logging = false },
            onSave = { amount, remarks -> viewModel.log(amount, remarks); logging = false },
        )
    }

    if (g != null) {
        editingEntry?.let { entryId ->
            val entry = entries.firstOrNull { it.id == entryId }
            if (entry == null) {
                editingEntry = null
            } else {
                GoalEntryDialog(
                    title = g.title,
                    numeric = entry.amount != null,
                    unit = g.unit,
                    initialAmount = entry.amount?.let { Goals.amount(it) } ?: "",
                    initialRemarks = entry.remarks ?: "",
                    confirm = "Save",
                    onDismiss = { editingEntry = null },
                    onSave = { amount, remarks -> viewModel.editEntry(entry.id, amount, remarks); editingEntry = null },
                    onDelete = { viewModel.deleteEntry(entry.id); editingEntry = null },
                )
            }
        }
    }

    if (g != null && editingGoal) {
        GoalDialog(
            goal = g,
            onDismiss = { editingGoal = false },
            onSave = { title, description, mode, days, unit, target, period ->
                viewModel.save(g.commitmentId, title, description, mode, days, unit, target, period)
                editingGoal = false
            },
            onDelete = { viewModel.delete(); editingGoal = false },
        )
    }
}

/** One finished week or month: its name, what was reached against the target, and "Reached" when the target was met. */
@Composable
private fun PeriodRow(label: String, value: String, reached: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val c = Commit.colors
    val t = Commit.type
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = Space.screenSide),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = t.body, color = c.ink, modifier = Modifier.weight(1f))
        Text(value, style = t.body.tnum(), color = c.muted)
        if (reached) Text("Reached", style = t.meta, color = accent, modifier = Modifier.padding(start = Space.m))
    }
}

/** "Once a week, due by Sunday" or "120 / 100 reps, achieved 1 Jan". */
private fun statusLine(goal: GoalEntity, entries: List<GoalEntryEntity>, today: LocalDate, zone: java.time.ZoneId): String =
    if (goal.mode.ticks) {
        val status: GoalStatus = Goals.status(goal, entries.maxOfOrNull { it.doneAt }, today, zone)
        GoalLabels.repeat(goal) + ", " + GoalLabels.status(goal, status, today).replaceFirstChar { it.lowercase() }
    } else {
        val progress = Goals.progress(goal, entries, today, zone)
        GoalLabels.progressLine(goal, progress) + (progress.achievedAt?.let { ", " + GoalLabels.achieved(it, zone).replaceFirstChar { ch -> ch.lowercase() } } ?: "")
    }

/**
 * One node on the timeline: a dot on a vertical line (the line starts at the first dot and ends at the last), the date
 * and the amount on one line, and the remark under them.
 */
@Composable
private fun TimelineRow(
    whenText: String,
    amount: String?,
    remarks: String?,
    accent: Color,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Commit.colors
    val t = Commit.type
    val dotCentre = 14.dp
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClickLabel = "Edit entry", onClick = onClick)) {
        Box(Modifier.width(28.dp).fillMaxHeight()) {
            if (!(first && last)) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (first) dotCentre else 0.dp)
                        .width(2.dp)
                        .then(if (last) Modifier.height(dotCentre) else Modifier.fillMaxHeight())
                        .background(c.track),
                )
            }
            Box(Modifier.align(Alignment.TopCenter).padding(top = dotCentre - 5.dp).size(10.dp).clip(CircleShape).background(accent))
        }
        Column(Modifier.weight(1f).padding(top = 6.dp, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(whenText, style = t.meta.tnum(), color = c.muted, modifier = Modifier.weight(1f))
                if (amount != null) Text(amount, style = t.body.tnum(), color = c.ink, modifier = Modifier.padding(start = Space.m))
            }
            if (!remarks.isNullOrBlank()) {
                Text(remarks, style = t.body, color = c.textStrong, overflow = TextOverflow.Ellipsis)
            } else if (amount == null) {
                Text("Done", style = t.body, color = c.ink)
            }
        }
    }
}
