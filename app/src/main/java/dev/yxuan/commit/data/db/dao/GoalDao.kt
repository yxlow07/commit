package dev.yxuan.commit.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import kotlinx.coroutines.flow.Flow

/** What a goal's entries add up to: when it was last done, the sum and highest amount, and how many there are. */
data class GoalAggregate(val goalId: String, val lastDoneAt: Long?, val total: Double?, val best: Double?, val entries: Int, val lowest: Double? = null)

/** One entry with its goal and group, for the History log. */
data class GoalEntryRow(
    val entryId: String,
    val goalId: String,
    val title: String,
    val mode: GoalMode,
    val unit: String?,
    val commitmentId: String,
    val commitmentName: String,
    val commitmentColor: Int,
    val doneAt: Long,
    val amount: Double?,
    val remarks: String?,
)

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals WHERE commitment_id = :commitmentId AND deleted = 0 ORDER BY sort_order, id")
    fun observeGoals(commitmentId: String): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE commitment_id = :commitmentId AND deleted = 0 ORDER BY sort_order, id")
    suspend fun getGoals(commitmentId: String): List<GoalEntity>

    /** Goals of every group that is not archived or deleted, for the Groups tab and the Agenda. */
    @Query(
        "SELECT g.* FROM goals g JOIN commitments c ON c.id = g.commitment_id " +
            "WHERE g.deleted = 0 AND c.deleted = 0 AND c.archived = 0 ORDER BY c.sort_order, g.sort_order, g.id"
    )
    fun observeActive(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun getGoal(id: String): GoalEntity?

    @Query(
        "SELECT goal_id AS goalId, MAX(done_at) AS lastDoneAt, SUM(amount) AS total, MAX(amount) AS best, COUNT(*) AS entries, MIN(amount) AS lowest " +
            "FROM goal_entries WHERE deleted = 0 GROUP BY goal_id"
    )
    fun observeAggregates(): Flow<List<GoalAggregate>>

    /** Entries of every goal in a group, oldest first (to work out when each target was reached). */
    @Query(
        "SELECT e.* FROM goal_entries e JOIN goals g ON g.id = e.goal_id " +
            "WHERE g.commitment_id = :commitmentId AND g.deleted = 0 AND e.deleted = 0 ORDER BY e.done_at, e.id"
    )
    fun observeGroupEntries(commitmentId: String): Flow<List<GoalEntryEntity>>

    /** Entries of the goals that reset (weekly or monthly): their value needs the entries of the current period. */
    @Query(
        "SELECT e.* FROM goal_entries e JOIN goals g ON g.id = e.goal_id " +
            "WHERE e.deleted = 0 AND g.deleted = 0 AND g.period IS NOT NULL"
    )
    fun observePeriodEntries(): Flow<List<GoalEntryEntity>>

    @Query("SELECT * FROM goals WHERE id = :id AND deleted = 0")
    fun observeGoal(id: String): Flow<GoalEntity?>

    /** One goal's entries, newest first, for its timeline. */
    @Query("SELECT * FROM goal_entries WHERE goal_id = :goalId AND deleted = 0 ORDER BY done_at DESC, id DESC")
    fun observeGoalEntries(goalId: String): Flow<List<GoalEntryEntity>>

    @Query("SELECT * FROM goal_entries WHERE goal_id = :goalId AND deleted = 0 ORDER BY done_at DESC, id DESC LIMIT 1")
    suspend fun latestEntry(goalId: String): GoalEntryEntity?

    @Query("SELECT * FROM goal_entries WHERE id = :id")
    suspend fun getEntry(id: String): GoalEntryEntity?

    @Query(
        "SELECT e.id AS entryId, e.goal_id AS goalId, g.title AS title, g.mode AS mode, g.unit AS unit, " +
            "g.commitment_id AS commitmentId, c.name AS commitmentName, c.color AS commitmentColor, " +
            "e.done_at AS doneAt, e.amount AS amount, e.remarks AS remarks " +
            "FROM goal_entries e JOIN goals g ON g.id = e.goal_id JOIN commitments c ON c.id = g.commitment_id " +
            "WHERE e.deleted = 0 AND g.deleted = 0 AND c.deleted = 0 AND e.done_at >= :since ORDER BY e.done_at DESC, e.id"
    )
    fun observeEntryRowsSince(since: Long): Flow<List<GoalEntryRow>>

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM goals WHERE commitment_id = :commitmentId")
    suspend fun maxOrder(commitmentId: String): Int

    @Upsert
    suspend fun upsert(goal: GoalEntity)

    @Upsert
    suspend fun upsertAll(goals: List<GoalEntity>)

    @Upsert
    suspend fun upsertEntry(entry: GoalEntryEntity)

    @Upsert
    suspend fun upsertEntries(entries: List<GoalEntryEntity>)

    @Query("SELECT * FROM goal_entries WHERE goal_id = :goalId AND deleted = 0")
    suspend fun getEntries(goalId: String): List<GoalEntryEntity>
}
