package dev.yxuan.commit.ui

import kotlinx.serialization.Serializable

/** Today (start). [newCommitment] opens the new-commitment dialog (widget empty state). */
@Serializable
data class TodayRoute(val newCommitment: Boolean = false)

@Serializable
data class CommitmentRoute(val id: String)

@Serializable
data class RoutineEditorRoute(val id: String)

@Serializable
object LiveWorkoutRoute

@Serializable
object ThemeRoute

@Serializable
object ArchivedRoute

@Serializable
data class SessionDetailRoute(val id: String)

/**
 * Recap screen; [kind] is a `RecapKind` name. With [epochDay] (from the History grid) it reviews that
 * day instead: what got done, the workouts, what was due and is still open. With [at] (epoch millis,
 * from a notification tapped on a later day) it shows the [kind] recap as it was built at that time.
 */
@Serializable
data class RecapRoute(val kind: String, val epochDay: Long = NO_DAY, val at: Long = NO_TIME) {
    companion object {
        const val NO_DAY = Long.MIN_VALUE
        const val NO_TIME = Long.MIN_VALUE
    }
}

/** Edit an existing todo ([todoId] set) or create one in [commitmentId]. */
@Serializable
data class TodoEditorRoute(val todoId: String? = null, val commitmentId: String? = null)

/** A list (commitment of type LIST): its entries. */
@Serializable
data class ListRoute(val id: String)

/** A goals group (commitment of type GOAL): its goals. */
@Serializable
data class GoalRoute(val id: String)

/** One goal: where it stands and the timeline of everything logged on it. */
@Serializable
data class GoalDetailRoute(val id: String)

/** A collection (commitment of type COLLECTION): its groups and items. */
@Serializable
data class CollectionRoute(val id: String)
