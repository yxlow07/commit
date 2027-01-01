package dev.yxuan.commit.data.db.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * How a goal is tracked. WEEKLY, MONTHLY and INTERVAL repeat: done once per calendar week or month, or
 * again N days after the last time. TOTAL adds up amounts (push-ups, wins); BEST keeps the highest value
 * (bench kg). TOTAL and BEST have a [GoalEntity.unit] and an optional [GoalEntity.target].
 */
enum class GoalMode {
    WEEKLY, MONTHLY, INTERVAL, TOTAL, BEST;

    val repeats: Boolean get() = this == WEEKLY || this == MONTHLY || this == INTERVAL
    val isNumeric: Boolean get() = this == TOTAL || this == BEST
}

/** One goal in a goals group (a commitment of type GOAL). Progress comes from its [GoalEntryEntity] rows. */
@Entity(
    tableName = "goals",
    indices = [Index(value = ["user_id", "updated_at"]), Index(value = ["commitment_id"])],
)
data class GoalEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "user_id") val userId: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    /** Phone-only: changed locally and not pushed yet. */
    @ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @ColumnInfo(name = "commitment_id") val commitmentId: String,
    val title: String,
    /** Optional notes; null when empty. */
    val description: String? = null,
    val mode: GoalMode = GoalMode.WEEKLY,
    /** For INTERVAL: due again this many days after the last entry. */
    @ColumnInfo(name = "repeat_days") val repeatDays: Int? = null,
    /** For TOTAL and BEST: what is counted ("reps", "kg", "wins"); null when none. */
    val unit: String? = null,
    /** For TOTAL and BEST: the value that counts as achieved; null when there is no target. */
    val target: Double? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

/**
 * One time a goal was done or logged: a tick for a repeating goal (no [amount]), an amount added for a
 * TOTAL goal, a value for a BEST goal. [remarks] is what the user wrote when logging it.
 */
@Entity(
    tableName = "goal_entries",
    indices = [Index(value = ["user_id", "updated_at"]), Index(value = ["goal_id", "done_at"]), Index(value = ["done_at"])],
)
data class GoalEntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "user_id") val userId: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    /** Phone-only: changed locally and not pushed yet. */
    @ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @ColumnInfo(name = "goal_id") val goalId: String,
    @ColumnInfo(name = "done_at") val doneAt: Long,
    val amount: Double? = null,
    val remarks: String? = null,
)
