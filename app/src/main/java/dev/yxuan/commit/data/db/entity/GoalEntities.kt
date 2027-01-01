package dev.yxuan.commit.data.db.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * How a goal is tracked. WEEKLY, MONTHLY and INTERVAL repeat: done once per calendar week or month, or
 * again N days after the last time. ONCE is a one-off: done once (meet someone, finish a course) and then finished for
 * good. TOTAL adds up amounts (push-ups, wins); BEST keeps the highest value
 * (bench kg); LOWEST is BEST where lower wins (a 5k time). The numeric modes have a [GoalEntity.unit] and an optional [GoalEntity.target].
 */
enum class GoalMode {
    WEEKLY, MONTHLY, INTERVAL, ONCE, TOTAL, BEST, LOWEST;

    val repeats: Boolean get() = this == WEEKLY || this == MONTHLY || this == INTERVAL
    val isNumeric: Boolean get() = this == TOTAL || this == BEST || this == LOWEST

    /** BEST and LOWEST keep one value: the highest, or for a time or a weight to lose, the lowest. */
    val keepsBest: Boolean get() = this == BEST || this == LOWEST

    /** Goals that are ticked off (with remarks) rather than given an amount: the repeating ones and ONCE. */
    val ticks: Boolean get() = !isNumeric
}

/** How often a number goal starts again from zero: each calendar week (Monday to Sunday) or month. */
enum class GoalPeriod(val key: String) {
    WEEKLY("weekly"), MONTHLY("monthly");

    companion object {
        fun of(key: String?): GoalPeriod? = entries.firstOrNull { it.key == key }
    }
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
    /** For the numeric modes: "weekly" or "monthly" when the value starts again each period (save 300 a month); null never resets. See [resets]. */
    val period: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
) {
    /** When this goal's value starts again, or null: only the numeric modes reset. */
    val resets: GoalPeriod? get() = if (mode.isNumeric) GoalPeriod.of(period) else null
}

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
