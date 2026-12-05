package dev.yxuan.commit.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import dev.yxuan.commit.appContainer

/**
 * Tab tap (F3.1): stores the selected commitment for this widget instance and redraws it. Rows
 * ticked on the previous tab are forgotten, so they disappear (spec: "until leaving the tab").
 */
class SelectTabAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val commitmentId = parameters[CommitmentIdParam] ?: return
        selectTab(context, glanceId, commitmentId)
    }
}

suspend fun selectTab(context: Context, glanceId: GlanceId, commitmentId: String) {
    updateAppWidgetState(context, glanceId) { prefs ->
        prefs[SelectedCommitmentKey] = commitmentId
        prefs.remove(RecentlyDoneKey)
    }
    CommitWidget().update(context, glanceId)
}

/**
 * Checkbox tap (F3.3): marks the todo done or not done in Room. A ticked row stays visible, checked,
 * until the tab changes; unticking before then restores it. The repository's change listener redraws
 * every widget and schedules a sync.
 */
class ToggleTodoAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val todoId = parameters[TodoIdParam] ?: return
        val done = parameters[DoneParam] ?: true
        keepTicked(context, glanceId, todoId, done, parameters[RowParam] ?: 0)
        context.appContainer.todoRepository.setDone(todoId, done = done)
        CommitWidget().update(context, glanceId)
    }
}

/** Remembers a row ticked on this tab (as "id|row"), so it is drawn checked where it was. */
private suspend fun keepTicked(context: Context, glanceId: GlanceId, id: String, done: Boolean, row: Int) {
    updateAppWidgetState(context, glanceId) { prefs ->
        val others = prefs[RecentlyDoneKey].orEmpty().filterNot { it.substringBefore('|') == id }.toSet()
        prefs[RecentlyDoneKey] = if (done) others + "$id|$row" else others
    }
}

/** A list entry's checkbox: ticks it off, or back on. */
class ToggleListItemAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[EntryIdParam] ?: return
        val done = parameters[DoneParam] ?: true
        keepTicked(context, glanceId, id, done, parameters[RowParam] ?: 0)
        context.appContainer.listRepository.setDone(id, done)
        CommitWidget().update(context, glanceId)
    }
}

/** A collection item's checkbox: marks it collected, or not. */
class ToggleCollectionItemAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[EntryIdParam] ?: return
        val done = parameters[DoneParam] ?: true
        keepTicked(context, glanceId, id, done, parameters[RowParam] ?: 0)
        context.appContainer.collectionRepository.setCollected(id, done)
        CommitWidget().update(context, glanceId)
    }
}
