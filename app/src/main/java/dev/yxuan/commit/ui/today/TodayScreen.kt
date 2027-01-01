package dev.yxuan.commit.ui.today

import androidx.compose.foundation.layout.heightIn
import dev.yxuan.commit.ui.components.reorderActions
import dev.yxuan.commit.ui.components.reorderDrag
import dev.yxuan.commit.ui.components.reorderLift
import dev.yxuan.commit.ui.components.ReorderHandle
import dev.yxuan.commit.ui.components.rememberReorderState
import dev.yxuan.commit.ui.workout.workoutSections
import dev.yxuan.commit.ui.workout.rememberWorkoutSections
import dev.yxuan.commit.ui.components.SectionHeading
import dev.yxuan.commit.ui.components.TodoRow
import androidx.compose.foundation.lazy.LazyListScope
import dev.yxuan.commit.ui.components.Glyph
import dev.yxuan.commit.ui.components.GlyphIcon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.yxuan.commit.ui.components.SectionHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.yxuan.commit.data.db.dao.RoutineSummary
import dev.yxuan.commit.data.db.entity.CommitmentEntity
import dev.yxuan.commit.data.db.entity.CommitmentType
import dev.yxuan.commit.data.db.entity.TodoEntity
import dev.yxuan.commit.data.repo.CommitmentRepository
import dev.yxuan.commit.data.repo.RoutineRepository
import dev.yxuan.commit.data.repo.TodoRepository
import dev.yxuan.commit.domain.TodoItem
import dev.yxuan.commit.domain.Weekdays
import dev.yxuan.commit.ui.AppViewModelFactory
import dev.yxuan.commit.ui.commitments.CommitmentDialog
import dev.yxuan.commit.ui.common.NotificationsOffNotice
import dev.yxuan.commit.ui.components.NavRow
import dev.yxuan.commit.ui.components.PrimaryButton
import dev.yxuan.commit.ui.components.PrimaryRoundButton
import dev.yxuan.commit.ui.components.TextAction
import dev.yxuan.commit.ui.format.DueLabels
import dev.yxuan.commit.ui.format.GoalLabels
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.domain.GoalStatus
import dev.yxuan.commit.domain.Goals
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.Space
import dev.yxuan.commit.ui.theme.tnum
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * One commitment row on the Groups tab. [count] is the open todos (null for workouts and
 * collections); [trailing] is the large right-hand text: the count, or "34/50" for a collection.
 */
data class TodayRow(val commitment: CommitmentEntity, val detail: String, val count: Int?, val trailing: String? = count?.toString())

/** One open todo in the time view, with the commitment it belongs to. */
data class AgendaRow(val item: TodoItem, val commitment: CommitmentEntity)

/** An open repeating goal in the time view: [dueAt] is the start of its due day, so it sorts and sections like a date-only todo. */
data class GoalAgendaRow(val goal: GoalEntity, val commitment: CommitmentEntity, val dueAt: Long?)

data class TodayState(
    val summary: String,
    val rows: List<TodayRow>,
    val loaded: Boolean,
    val agenda: List<AgendaRow> = emptyList(),
    val goalAgenda: List<GoalAgendaRow> = emptyList(),
)

/** Everything the Today view model builds its state from. */
private class Sources(
    val list: List<CommitmentEntity>,
    val open: List<TodoEntity>,
    val routines: List<RoutineSummary>,
    val progress: List<dev.yxuan.commit.data.db.dao.CollectionProgress>,
    val listProgress: List<dev.yxuan.commit.data.db.dao.ListProgress>,
)

class TodayViewModel(
    private val commitments: CommitmentRepository,
    private val todoRepository: TodoRepository,
    routines: RoutineRepository,
    collections: dev.yxuan.commit.data.repo.CollectionRepository,
    lists: dev.yxuan.commit.data.repo.ListRepository,
    private val goals: dev.yxuan.commit.data.repo.GoalRepository,
    private val clock: Clock,
) : ViewModel() {
    private val sources = combine(
        commitments.observeActive(), todoRepository.observeOpenAll(), routines.observeSummaries(), collections.observeProgress(),
        lists.observeProgress(),
    ) { list, open, routineList, progress, listProgress -> Sources(list, open, routineList, progress, listProgress) }

    val state: StateFlow<TodayState> = combine(sources, goals.observeActive(), goals.observeAggregates(), goals.observePeriodEntries()) { s, goalList, aggregates, periodEntries ->
        build(
            s.list, s.open, s.routines, s.progress.associateBy { it.commitmentId }, s.listProgress.associateBy { it.commitmentId },
            goalList, aggregates.associateBy { it.goalId }, periodEntries.groupBy { it.goalId },
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayState("", emptyList(), loaded = false))

    fun reorder(ids: List<String>) {
        viewModelScope.launch { commitments.reorder(ids) }
    }

    fun setDone(todoId: String, done: Boolean) {
        viewModelScope.launch { todoRepository.setDone(todoId, done) }
    }

    /** Ticks a repeating goal from the Agenda, with what was written in the Done dialog. */
    fun completeGoal(goalId: String, remarks: String) {
        viewModelScope.launch { goals.log(goalId, null, remarks) }
    }

    fun create(name: String, type: CommitmentType, color: Int, showInWidget: Boolean) {
        viewModelScope.launch { commitments.create(name, type, color, showInWidget) }
    }

    private fun build(
        list: List<CommitmentEntity>,
        open: List<TodoEntity>,
        routineList: List<RoutineSummary>,
        progress: Map<String, dev.yxuan.commit.data.db.dao.CollectionProgress>,
        listProgress: Map<String, dev.yxuan.commit.data.db.dao.ListProgress>,
        goalList: List<GoalEntity>,
        goalAggregates: Map<String, dev.yxuan.commit.data.db.dao.GoalAggregate>,
        periodEntries: Map<String, List<dev.yxuan.commit.data.db.entity.GoalEntryEntity>>,
    ): TodayState {
        val today = LocalDate.now(clock)
        val goalsByGroup = goalList.groupBy { it.commitmentId }
        val byId = list.associateBy { it.id }
        // Repeating goals that are open now: they count towards "due today" and sit on the Agenda.
        val tickGoals = goalList.filter { it.mode.ticks && byId[it.commitmentId]?.type == CommitmentType.GOAL }
            .map { g -> g to Goals.status(g, goalAggregates[g.id]?.lastDoneAt, today, clock.zone) }
        val openGoals = tickGoals.mapNotNull { (g, s) -> (s as? GoalStatus.Open)?.let { g to it } }
        // One-off goals not done yet have no day: they sit under "No date".
        val undatedGoals = tickGoals.filter { it.second is GoalStatus.Undated }.map { it.first }
        val items = open.map { TodoItem.of(it, clock) }.filter { !it.isDone }
        val byCommitment = items.groupBy { it.todo.commitmentId }
        val late = items.count { DueLabels.isLate(it.dueAt, it.hasTime, clock) } + openGoals.count { it.second.overdueDays > 0 }
        val dueToday = items.count { !DueLabels.isLate(it.dueAt, it.hasTime, clock) && it.dueAt?.let { d -> day(d) == today } == true } +
            openGoals.count { it.second.overdueDays == 0 && it.second.dueDay == today }
        val plannedToday = routineList.filter { Weekdays.isPlanned(it.routine.plannedDays, today) }.map { it.routine.name }

        val sentence = buildString {
            when {
                dueToday == 0 && late == 0 -> append("Nothing due today.")
                late == 0 -> append("$dueToday due today.")
                dueToday == 0 -> append("$late overdue.")
                else -> append("$dueToday due today, $late overdue.")
            }
            if (plannedToday.isNotEmpty()) append(" ${plannedToday.joinToString(" and ")} today.")
        }

        val rows = list.map { c ->
            when (c.type) {
                CommitmentType.WORKOUT -> {
                    val mine = routineList.filter { it.routine.commitmentId == c.id }
                    TodayRow(c, workoutDetail(mine, today), null)
                }
                CommitmentType.COLLECTION -> {
                    val p = progress[c.id]
                    val detail = when {
                        p == null || p.total == 0 -> "Nothing in it yet"
                        p.collected == p.total -> "All ${p.total} collected"
                        else -> "${p.total - p.collected} still to find"
                    }
                    TodayRow(c, detail, null, trailing = p?.let { "${it.collected}/${it.total}" })
                }
                CommitmentType.LIST -> {
                    val p = listProgress[c.id]
                    val detail = when {
                        p == null || p.total == 0 -> "Nothing on it yet"
                        p.open == 0 -> "All ticked off"
                        p.open == p.total -> "${p.total} on the list"
                        else -> "${p.total - p.open} ticked off"
                    }
                    TodayRow(c, detail, null, trailing = p?.open?.takeIf { it > 0 }?.toString())
                }
                CommitmentType.GOAL -> {
                    val s = Goals.summarize(goalsByGroup[c.id].orEmpty(), goalAggregates, today, clock.zone, periodEntries)
                    TodayRow(c, GoalLabels.summary(s), null, trailing = s.due.takeIf { it > 0 }?.toString())
                }
                CommitmentType.STANDARD -> {
                    val mine = byCommitment[c.id].orEmpty()
                    TodayRow(c, todoDetail(mine, today), mine.size)
                }
            }
        }
        val goalAgenda = (openGoals.map { (g, open) -> GoalAgendaRow(g, byId.getValue(g.commitmentId), Goals.dueAt(open, clock.zone)) } +
            undatedGoals.map { g -> GoalAgendaRow(g, byId.getValue(g.commitmentId), null) })
            .sortedWith(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { it.goal.title.lowercase() }))
        val agenda = items.sortedWith(TodoItem.ORDER).mapNotNull { i ->
            byId[i.todo.commitmentId]?.takeIf { it.type == CommitmentType.STANDARD }?.let { AgendaRow(i, it) }
        }
        return TodayState(sentence, rows, loaded = true, agenda = agenda, goalAgenda = goalAgenda)
    }

    private fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(clock.zone).toLocalDate()

    /** "1 overdue, next due today", "Next due Fri", "No due dates", "Nothing open". */
    private fun todoDetail(items: List<TodoItem>, today: LocalDate): String {
        if (items.isEmpty()) return "Nothing open"
        val late = items.count { DueLabels.isLate(it.dueAt, it.hasTime, clock) }
        val next = items.filter { it.dueAt != null && !DueLabels.isLate(it.dueAt, it.hasTime, clock) }.minByOrNull { it.dueAt!! }
        val nextText = next?.let { "next due " + relativeDay(day(it.dueAt!!), today) }
        return when {
            late > 0 && nextText != null -> "$late overdue, $nextText"
            late > 0 -> "$late overdue"
            nextText != null -> nextText.replaceFirstChar { it.uppercase() }
            else -> "No due dates"
        }
    }

    /** "Push Day today", "Next: Pull Day Mon", "No workout planned". */
    private fun workoutDetail(routines: List<RoutineSummary>, today: LocalDate): String {
        if (routines.isEmpty()) return "No routines yet"
        routines.firstOrNull { Weekdays.isPlanned(it.routine.plannedDays, today) }?.let { return "${it.routine.name} today" }
        for (i in 1..7) {
            val d = today.plusDays(i.toLong())
            routines.firstOrNull { Weekdays.isPlanned(it.routine.plannedDays, d) }?.let {
                return "Next: ${it.routine.name} ${relativeDay(d, today)}"
            }
        }
        return "No workout planned"
    }

    private fun relativeDay(d: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, d)) {
        0L -> "today"
        1L -> "tomorrow"
        in 2..6 -> d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
        else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }
}

/** Today (nav: Today): the date, a one-line summary and one row per commitment. */
@Composable
fun TodayScreen(
    onOpenCommitment: (String) -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenList: (String) -> Unit,
    onOpenGoal: (String) -> Unit,
    onOpenRoutine: (String) -> Unit,
    onOpenLive: () -> Unit,
    modifier: Modifier = Modifier,
    startCreating: Boolean = false,
    viewModel: TodayViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = Commit.colors
    val t = Commit.type
    var creating by remember { mutableStateOf(startCreating) }
    // The + beside a section heading: a new commitment of that type, without the Type picker.
    var creatingIn by remember { mutableStateOf<CommitmentType?>(null) }
    val today = LocalDate.now()

    // Commitments and routines reorder by dragging their grip, or holding the row.
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    val workouts = rememberWorkoutSections(onOpenRoutine, listState)
    reorder.sync(state.rows.map { it.commitment.id })
    val rowsById = state.rows.associateBy { it.commitment.id }
    val shownRows = reorder.order.mapNotNull { rowsById[it] }
    val saveOrder: (List<String>) -> Unit = { viewModel.reorder(it) }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = dev.yxuan.commit.ui.components.ScreenPadding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // The month sits on the numeral's baseline, so both blocks share one bottom line.
                        Text(today.dayOfMonth.toString(), style = t.displayXl.copy(lineHeight = 80.sp, letterSpacing = (-4).sp), color = c.ink, modifier = Modifier.alignBy(LastBaseline))
                        Column(Modifier.alignBy(LastBaseline)) {
                            Text(today.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())), style = t.bodyL.copy(fontWeight = FontWeight.Medium, lineHeight = 21.sp), color = c.ink)
                            Text(today.format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault())), style = t.bodyL.copy(lineHeight = 21.sp), color = c.muted)
                        }
                    }
                    PrimaryRoundButton(onClick = { creating = true }, contentDescription = "New commitment")
                }
                if (state.loaded && state.rows.isNotEmpty()) {
                    Text(state.summary, style = t.bodyL, color = c.textStrong, modifier = Modifier.widthIn(max = 300.dp))
                }
                NotificationsOffNotice()
            }
            Spacer(Modifier.height(Space.xxxl))
        }

        if (state.loaded && state.rows.isEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
                    Text("Add your first commitment", style = t.bodyL, color = c.textStrong)
                    PrimaryButton("New commitment", onClick = { creating = true })
                }
            }
        }

        // Todo commitments first, then workout commitments under their own heading. Each group is
        // reordered on its own: drag by the handle, or hold anywhere on the row.
        val todoRows = shownRows.filter { it.commitment.type == CommitmentType.STANDARD }
        val collectionRows = shownRows.filter { it.commitment.type == CommitmentType.COLLECTION }
        val listRows = shownRows.filter { it.commitment.type == CommitmentType.LIST }
        val goalRows = shownRows.filter { it.commitment.type == CommitmentType.GOAL }

        fun group(rows: List<TodayRow>) {
            val groupIds = rows.map { it.commitment.id }
            items(rows, key = { it.commitment.id }) { row ->
                val accent = Color(row.commitment.color)
                val id = row.commitment.id
                NavRow(
                    leading = { ReorderHandle(reorder, id, groupIds, saveOrder) },
                    trailingColor = accent,
                    detailColor = lerp(c.muted, accent, 0.35f),
                    title = row.commitment.name,
                    detail = row.detail,
                    trailing = row.trailing,
                    titleStyle = t.titleDialog.copy(fontWeight = FontWeight.Medium),
                    trailingStyle = t.tabSelected.tnum(),
                    minHeight = 64.dp,
                    onClick = {
                        when (row.commitment.type) {
                            CommitmentType.COLLECTION -> onOpenCollection(row.commitment.id)
                            CommitmentType.LIST -> onOpenList(row.commitment.id)
                            CommitmentType.GOAL -> onOpenGoal(row.commitment.id)
                            else -> onOpenCommitment(row.commitment.id)
                        }
                    },
                    modifier = Modifier
                        .then(if (reorder.dragging == id) Modifier else Modifier.animateItem())
                        .reorderLift(reorder, id)
                        .reorderDrag(reorder, id, groupIds, saveOrder)
                        .padding(bottom = Space.xs)
                        .semantics { customActions = reorderActions(id, groupIds) { viewModel.reorder(mergeGroup(reorder.order, it)) } },
                )
            }
        }

        if (state.rows.isNotEmpty()) {
            item(key = "commitments-header") {
                GroupHeader("Commitments", addLabel = "New commitment", onAdd = { creatingIn = CommitmentType.STANDARD })
            }
            group(todoRows)
        }
        workoutSections(workouts, onOpenRoutine, onOpenLive, topGap = state.rows.isNotEmpty())
        // Lists: undated, app-only; each with how many entries are still open.
        if (listRows.isNotEmpty()) {
            item(key = "lists-header") {
                GroupHeader("Lists", Modifier.padding(top = Space.xxl), addLabel = "New list", onAdd = { creatingIn = CommitmentType.LIST })
            }
            group(listRows)
        }
        // Goals: repeating goals and numbers to reach; each group says how many are due and achieved.
        if (goalRows.isNotEmpty()) {
            item(key = "goals-header") {
                GroupHeader("Goals", Modifier.padding(top = Space.xxl), addLabel = "New goals group", onAdd = { creatingIn = CommitmentType.GOAL })
            }
            group(goalRows)
        }
        // Collections: standalone trackers, each with how much of it is collected.
        if (collectionRows.isNotEmpty()) {
            item(key = "collections-header") {
                GroupHeader("Collections", Modifier.padding(top = Space.xxl), addLabel = "New collection", onAdd = { creatingIn = CommitmentType.COLLECTION })
            }
            group(collectionRows)
        }
    }

    if (creating) {
        CommitmentDialog(
            initial = null,
            onDismiss = { creating = false },
            onSave = { name, type, color, show -> viewModel.create(name, type, color, show); creating = false },
        )
    }
    creatingIn?.let { type ->
        CommitmentDialog(
            initial = null,
            fixedType = type,
            onDismiss = { creatingIn = null },
            onSave = { name, t, color, show -> viewModel.create(name, t, color, show); creatingIn = null },
        )
    }
}

/** A section's name, as tall as the workout headings that carry a pencil, so the spacing matches. With [onAdd] it carries a + that adds to this section. */
@Composable
private fun GroupHeader(text: String, modifier: Modifier = Modifier, addLabel: String? = null, onAdd: (() -> Unit)? = null) {
    if (addLabel != null && onAdd != null) SectionHeader(text, Glyph.Plus, addLabel, onAdd, modifier.heightIn(min = 44.dp))
    else SectionHeader(text, modifier.heightIn(min = 44.dp)) {}
}

/**
 * The Agenda: every open todo across commitments in due order, under Overdue, Today, Tomorrow,
 * This week, Later and No date (empty sections hidden). Rows are the shared todo row; the second
 * line names the commitment, tinted toward its colour.
 */
internal fun LazyListScope.timeSections(
    rows: List<AgendaRow>,
    goalRows: List<GoalAgendaRow>,
    onEdit: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onOpenGoal: (String) -> Unit,
    onTickGoal: (GoalAgendaRow) -> Unit,
) {
    val clock = Clock.systemDefaultZone()
    val today = LocalDate.now(clock)
    fun day(m: Long) = Instant.ofEpochMilli(m).atZone(clock.zone).toLocalDate()
    fun sectionOf(d: Long?, hasTime: Boolean) = when {
        d == null -> "No date"
        DueLabels.isLate(d, hasTime, clock) -> "Overdue"
        else -> when (ChronoUnit.DAYS.between(today, day(d))) {
            0L -> "Today"
            1L -> "Tomorrow"
            in 2..6 -> "This week"
            else -> "Later"
        }
    }
    // Todos keep their order; a section's goals follow its todos.
    val sections = linkedMapOf<String, MutableList<Any>>()
    for (r in rows) sections.getOrPut(sectionOf(r.item.dueAt, r.item.hasTime)) { mutableListOf() } += r
    for (g in goalRows) sections.getOrPut(sectionOf(g.dueAt, false)) { mutableListOf() } += g
    if (rows.isEmpty() && goalRows.isEmpty()) {
        item(key = "time-empty") {
            Text("Nothing open.", style = Commit.type.bodyL, color = Commit.colors.textStrong)
        }
        return
    }
    for (title in listOf("Overdue", "Today", "Tomorrow", "This week", "Later", "No date")) {
        val list = sections[title] ?: continue
        item(key = "time-$title") {
            SectionHeading(title, Modifier.padding(top = Space.l, bottom = Space.xs), danger = title == "Overdue")
        }
        items(list, key = { (it as? AgendaRow)?.let { r -> "time-" + r.item.todo.id } ?: ("goal-" + (it as GoalAgendaRow).goal.id) }) { entry ->
            if (entry is GoalAgendaRow) {
                TodoRow(
                    due = DueLabels.open(entry.dueAt, false, clock),
                    title = entry.goal.title,
                    checked = false,
                    onCheckedChange = { onTickGoal(entry) },
                    onClick = { onOpenGoal(entry.goal.id) },
                    secondLine = entry.commitment.name + ", " + GoalLabels.repeat(entry.goal),
                    secondLineColor = lerp(Commit.colors.muted, Color(entry.commitment.color), 0.35f),
                    modifier = Modifier.animateItem(),
                )
                return@items
            }
            val r = entry as AgendaRow
            val i = r.item
            val second = listOfNotNull(
                r.commitment.name,
                if (i.isRecurring) dev.yxuan.commit.domain.Recurrence.label(i.todo) else null,
            ).joinToString(", ")
            TodoRow(
                due = DueLabels.open(i.dueAt, i.hasTime, clock),
                title = i.todo.title,
                checked = false,
                onCheckedChange = { onToggle(i.todo.id, it) },
                onClick = { onEdit(i.todo.id) },
                secondLine = second,
                secondLineColor = lerp(Commit.colors.muted, Color(r.commitment.color), 0.35f),
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/** [order] with the members of one group put in [groupOrder]'s sequence, in the slots they held. */
internal fun mergeGroup(order: List<String>, groupOrder: List<String>): List<String> {
    val members = groupOrder.toSet()
    val next = groupOrder.iterator()
    return order.map { if (it in members) next.next() else it }
}
