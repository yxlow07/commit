package dev.yxuan.commit.ui.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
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
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.data.repo.CommitmentRepository
import dev.yxuan.commit.data.repo.GoalRepository
import dev.yxuan.commit.domain.GoalStatus
import dev.yxuan.commit.domain.Goals
import dev.yxuan.commit.ui.AppViewModelFactory
import dev.yxuan.commit.ui.GoalRoute
import dev.yxuan.commit.ui.commitments.CommitmentDialog
import dev.yxuan.commit.ui.components.CommitCheckbox
import dev.yxuan.commit.ui.components.Glyph
import dev.yxuan.commit.ui.components.IconAction
import dev.yxuan.commit.ui.components.PrimaryRoundButton
import dev.yxuan.commit.ui.components.PushedTopBar
import dev.yxuan.commit.ui.components.ScreenTitle
import dev.yxuan.commit.ui.components.TextAction
import dev.yxuan.commit.ui.components.rememberReorderState
import dev.yxuan.commit.ui.components.reorderDrag
import dev.yxuan.commit.ui.components.reorderLift
import dev.yxuan.commit.ui.format.GoalLabels
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.Space
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

class GoalsViewModel(
    savedStateHandle: SavedStateHandle,
    private val commitments: CommitmentRepository,
    private val repo: GoalRepository,
) : ViewModel() {
    val id: String = savedStateHandle.toRoute<GoalRoute>().id

    val commitment: StateFlow<CommitmentEntity?> =
        commitments.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until loaded. */
    val goals: StateFlow<List<GoalEntity>?> =
        repo.observeGoals(id).map<List<GoalEntity>, List<GoalEntity>?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Every entry of the group's goals, oldest first. */
    val entries: StateFlow<List<GoalEntryEntity>> =
        repo.observeGroupEntries(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(goalId: String?, title: String, description: String, mode: GoalMode, repeatDays: Int?, unit: String?, target: Double?, period: String?) =
        launch { repo.save(goalId, id, title, description, mode, repeatDays, unit, target, period) }

    fun log(goalId: String, amount: Double?, remarks: String) = launch { repo.log(goalId, amount, remarks) }
    fun undoLast(goalId: String) = launch { repo.undoLast(goalId) }
    fun delete(goalId: String) = launch { repo.delete(goalId) }
    fun reorder(ids: List<String>) = launch { repo.reorder(id, ids) }
    fun update(name: String, color: Int, showInWidget: Boolean) = launch { commitments.update(id, name, color, showInWidget) }
    fun archive() = launch { commitments.archive(id) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

private const val NEW = "new"

/**
 * A goals group (commitment type GOAL). Repeating goals have a tick and say when they are due; totals and bests show
 * their number, a thin bar towards the target, and a Log button. Tap a goal to open its timeline, hold and drag to reorder.
 */
@Composable
fun GoalsScreen(onBack: () -> Unit, onOpenGoal: (String) -> Unit, viewModel: GoalsViewModel = viewModel(factory = AppViewModelFactory)) {
    val commitment by viewModel.commitment.collectAsStateWithLifecycle()
    val loaded by viewModel.goals.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var editingGroup by remember { mutableStateOf(false) }
    // The goal being edited (NEW for a new one) and the goal being ticked or logged.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var logging by rememberSaveable { mutableStateOf<String?>(null) }
    val c = Commit.colors
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    val clock = remember { Clock.systemDefaultZone() }

    LaunchedEffect(commitment?.archived) {
        if (commitment?.archived == true) onBack()
    }

    val all = loaded.orEmpty()
    SideEffect { reorder.sync(all.map { it.id }) }
    val byId = all.associateBy { it.id }
    val shown = reorder.order.mapNotNull { byId[it] }.takeIf { it.size == all.size } ?: all
    val ids = shown.map { it.id }
    val name = commitment?.name ?: ""
    val accent = commitment?.let { Color(it.color) } ?: c.muted
    val save: (List<String>) -> Unit = { viewModel.reorder(it) }
    val today = LocalDate.now(clock)
    val byGoal = entries.groupBy { it.goalId }
    val summary = Goals.summarize(all, byGoal.mapValues { (id, list) -> Goals.aggregate(id, list) }, today, clock.zone, byGoal)

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 120.dp)) {
            item(key = "header") {
                PushedTopBar(onBack = onBack, backLabel = "Back to Groups") {
                    IconAction(Glyph.Pencil, "Edit $name", onClick = { editingGroup = true })
                }
                Column(Modifier.padding(horizontal = Space.screenSide).padding(top = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    ScreenTitle(name)
                    Text(if (loaded == null) "" else GoalLabels.summary(summary), style = Commit.type.meta, color = c.muted)
                }
                Spacer(Modifier.height(Space.l))
            }
            if (loaded != null && all.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "Add the first goal with +.", style = Commit.type.body, color = c.textStrong,
                        modifier = Modifier.padding(horizontal = Space.screenSide, vertical = Space.s),
                    )
                }
            }
            items(shown, key = { it.id }) { goal ->
                fun moved(delta: Int): List<String>? {
                    val from = ids.indexOf(goal.id)
                    val to = from + delta
                    if (from < 0 || to !in ids.indices) return null
                    return ids.toMutableList().apply { add(to, removeAt(from)) }
                }
                GoalRow(
                    goal = goal,
                    entries = byGoal[goal.id].orEmpty(),
                    today = today,
                    accent = accent,
                    onTick = { checked -> if (checked) logging = goal.id else viewModel.undoLast(goal.id) },
                    onLog = { logging = goal.id },
                    onClick = { onOpenGoal(goal.id) },
                    modifier = Modifier
                        .then(if (reorder.dragging == goal.id) Modifier else Modifier.animateItem())
                        .reorderLift(reorder, goal.id)
                        .reorderDrag(reorder, goal.id, ids, save)
                        .semantics {
                            customActions = listOfNotNull(
                                moved(-1)?.let { list -> CustomAccessibilityAction("Move up") { save(list); true } },
                                moved(1)?.let { list -> CustomAccessibilityAction("Move down") { save(list); true } },
                            )
                        }
                        .padding(horizontal = Space.screenSide),
                )
            }
        }
        if (commitment != null) {
            PrimaryRoundButton(
                contentDescription = "Add a goal to $name",
                onClick = { editing = NEW },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = Space.screenSide, bottom = Space.xxl),
            )
        }
    }

    editing?.let { id ->
        val goal = if (id == NEW) null else all.firstOrNull { it.id == id }
        if (id == NEW || goal != null) {
            GoalDialog(
                goal = goal,
                onDismiss = { editing = null },
                onSave = { title, description, mode, days, unit, target, period ->
                    viewModel.save(goal?.id, title, description, mode, days, unit, target, period)
                    editing = null
                },
                onDelete = goal?.let { { viewModel.delete(it.id); editing = null } },
            )
        }
    }

    logging?.let { id ->
        val goal = all.firstOrNull { it.id == id }
        if (goal == null) {
            logging = null
        } else {
            val progress = if (goal.mode.isNumeric) Goals.progress(goal, byGoal[id].orEmpty(), today, clock.zone) else null
            GoalEntryDialog(
                title = if (goal.mode.isNumeric) "Log ${goal.title}" else "Done: ${goal.title}",
                numeric = goal.mode.isNumeric,
                unit = goal.unit,
                initialAmount = when {
                    goal.mode == GoalMode.TOTAL -> "1"
                    goal.mode.keepsBest && progress != null && progress.value > 0 -> Goals.amount(progress.value)
                    else -> ""
                },
                initialRemarks = "",
                confirm = if (goal.mode.isNumeric) "Log" else "Done",
                onDismiss = { logging = null },
                onSave = { amount, remarks -> viewModel.log(goal.id, amount, remarks); logging = null },
            )
        }
    }

    if (editingGroup && commitment != null) {
        CommitmentDialog(
            initial = commitment,
            onDismiss = { editingGroup = false },
            onSave = { n, _, color, show -> viewModel.update(n, color, show); editingGroup = false },
            onArchive = { viewModel.archive(); editingGroup = false },
        )
    }
}

/** One goal: title and a status line on the left; a tick (repeating) or a Log button (total, best) on the right. */
@Composable
private fun GoalRow(
    goal: GoalEntity,
    entries: List<GoalEntryEntity>,
    today: LocalDate,
    accent: Color,
    onTick: (Boolean) -> Unit,
    onLog: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Commit.colors
    val t = Commit.type
    val zone = remember { Clock.systemDefaultZone().zone }
    val tint = lerp(c.muted, accent, 0.35f)
    Row(modifier.fillMaxWidth().heightIn(min = Space.rowApp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).heightIn(min = Space.rowApp).clickable(onClick = onClick).padding(vertical = 6.dp), verticalArrangement = Arrangement.Center) {
            if (goal.mode.ticks) {
                val status = Goals.status(goal, entries.maxOfOrNull { it.doneAt }, today, zone)
                val done = status is GoalStatus.Done || status is GoalStatus.Finished
                Text(goal.title, style = t.body, color = if (done) c.muted else c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val overdue = status is GoalStatus.Open && status.overdueDays > 0
                Text(
                    GoalLabels.repeat(goal) + ", " + GoalLabels.status(goal, status, today).replaceFirstChar { it.lowercase() },
                    style = t.meta, color = if (overdue) c.danger else tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            } else {
                val progress = Goals.progress(goal, entries, today, zone)
                Text(goal.title, style = t.body, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    GoalLabels.progressLine(goal, progress) + (progress.achievedAt?.let { ", " + GoalLabels.achieved(it, zone).replaceFirstChar { ch -> ch.lowercase() } } ?: ""),
                    style = t.meta, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                progress.fraction?.let { ProgressBar(it, accent, Modifier.padding(top = 6.dp, end = Space.m)) }
            }
        }
        if (goal.mode.ticks) {
            val done = Goals.status(goal, entries.maxOfOrNull { it.doneAt }, today, zone).let { it is GoalStatus.Done || it is GoalStatus.Finished }
            CommitCheckbox(done, onTick, goal.title, Modifier.offset(x = 10.dp))
        } else {
            TextAction("Log", onClick = onLog, color = accent)
        }
    }
}

/** A 4 dp track with the done part filled. */
@Composable
internal fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Commit.colors.fill)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color))
    }
}
