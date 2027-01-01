package dev.yxuan.commit.data.repo

import dev.yxuan.commit.data.db.AppDatabase
import dev.yxuan.commit.data.db.dao.GoalAggregate
import dev.yxuan.commit.data.db.dao.GoalEntryRow
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.data.db.entity.GoalPeriod
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.util.UUID

/**
 * Goals (a commitment of type GOAL) and their entries. Repeating goals get an entry per tick; TOTAL and
 * BEST goals get an entry with an amount. Progress is always worked out from the entries, never stored,
 * so two devices can't disagree. Every write marks rows dirty and calls [listener], so sync uploads it.
 */
class GoalRepository(
    db: AppDatabase,
    private val clock: Clock,
    private val listener: DataChangeListener,
) {
    private val dao = db.goalDao()

    fun observeGoals(commitmentId: String): Flow<List<GoalEntity>> = dao.observeGoals(commitmentId)
    fun observeActive(): Flow<List<GoalEntity>> = dao.observeActive()
    fun observeGoal(id: String): Flow<GoalEntity?> = dao.observeGoal(id)
    fun observeGoalEntries(goalId: String): Flow<List<GoalEntryEntity>> = dao.observeGoalEntries(goalId)
    fun observeAggregates(): Flow<List<GoalAggregate>> = dao.observeAggregates()

    fun observePeriodEntries() = dao.observePeriodEntries()
    fun observeGroupEntries(commitmentId: String): Flow<List<GoalEntryEntity>> = dao.observeGroupEntries(commitmentId)
    fun observeEntryRowsSince(since: Long): Flow<List<GoalEntryRow>> = dao.observeEntryRowsSince(since)

    /**
     * Adds a goal at the end of the group ([goalId] null) or updates one. A blank title saves nothing. Fields that
     * don't belong to the [mode] are cleared, so a goal switched from Total to Weekly doesn't keep a stale unit.
     */
    suspend fun save(
        goalId: String?,
        commitmentId: String,
        title: String,
        description: String?,
        mode: GoalMode,
        repeatDays: Int?,
        unit: String?,
        target: Double?,
        period: String? = null,
    ) {
        if (title.isBlank()) return
        val base = if (goalId == null) {
            GoalEntity(
                id = UUID.randomUUID().toString(), updatedAt = 0, commitmentId = commitmentId,
                title = "", sortOrder = dao.maxOrder(commitmentId) + 1,
            )
        } else {
            dao.getGoal(goalId) ?: return
        }
        write(
            base.copy(
                title = title.trim(),
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                mode = mode,
                repeatDays = if (mode == GoalMode.INTERVAL) (repeatDays ?: 1).coerceAtLeast(1) else null,
                unit = if (mode.isNumeric) unit?.trim()?.takeIf { it.isNotEmpty() } else null,
                target = if (mode.isNumeric) target?.takeIf { it > 0 } else null,
                period = if (mode.isNumeric) GoalPeriod.of(period)?.key else null,
            )
        )
    }

    /** Records an entry now: a tick for a repeating goal ([amount] null), an amount or value for a numeric one. */
    suspend fun log(goalId: String, amount: Double?, remarks: String?, at: Long = clock.millis()) {
        val goal = dao.getGoal(goalId) ?: return
        val value = if (goal.mode.isNumeric) amount ?: return else null
        dao.upsertEntry(
            GoalEntryEntity(
                id = UUID.randomUUID().toString(), updatedAt = clock.millis(), goalId = goalId, doneAt = at,
                amount = value, remarks = remarks?.trim()?.takeIf { it.isNotEmpty() },
            )
        )
        listener.onDataChanged()
    }

    /** Takes back the latest entry of a goal (un-ticking it). */
    suspend fun undoLast(goalId: String) {
        val last = dao.latestEntry(goalId) ?: return
        dao.upsertEntry(last.copy(deleted = true, updatedAt = clock.millis(), dirty = true))
        listener.onDataChanged()
    }

    suspend fun editEntry(entryId: String, amount: Double?, remarks: String?) {
        val entry = dao.getEntry(entryId) ?: return
        val goal = dao.getGoal(entry.goalId) ?: return
        dao.upsertEntry(
            entry.copy(
                amount = if (goal.mode.isNumeric) amount ?: entry.amount else null,
                remarks = remarks?.trim()?.takeIf { it.isNotEmpty() },
                updatedAt = clock.millis(), dirty = true,
            )
        )
        listener.onDataChanged()
    }

    suspend fun deleteEntry(entryId: String) {
        val entry = dao.getEntry(entryId) ?: return
        dao.upsertEntry(entry.copy(deleted = true, updatedAt = clock.millis(), dirty = true))
        listener.onDataChanged()
    }

    /** Deletes a goal and its entries (they would be orphans otherwise). */
    suspend fun delete(goalId: String) {
        val goal = dao.getGoal(goalId) ?: return
        val now = clock.millis()
        val entries = dao.getEntries(goalId).map { it.copy(deleted = true, updatedAt = now, dirty = true) }
        if (entries.isNotEmpty()) dao.upsertEntries(entries)
        dao.upsert(goal.copy(deleted = true, updatedAt = now, dirty = true))
        listener.onDataChanged()
    }

    /** Saves [ids] as the new order of those goals, reusing the positions they held between them. */
    suspend fun reorder(commitmentId: String, ids: List<String>) {
        val byId = dao.getGoals(commitmentId).associateBy { it.id }
        val moved = ids.mapNotNull { byId[it] }
        val slots = moved.map { it.sortOrder }.sorted()
        val now = clock.millis()
        val changed = moved.zip(slots).mapNotNull { (goal, slot) ->
            if (goal.sortOrder == slot) null else goal.copy(sortOrder = slot, updatedAt = now, dirty = true)
        }
        if (changed.isEmpty()) return
        dao.upsertAll(changed)
        listener.onDataChanged()
    }

    private suspend fun write(goal: GoalEntity) {
        dao.upsert(goal.copy(updatedAt = clock.millis(), dirty = true))
        listener.onDataChanged()
    }
}
