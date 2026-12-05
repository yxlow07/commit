package dev.yxuan.commit.data.repo

import dev.yxuan.commit.data.db.AppDatabase
import dev.yxuan.commit.data.db.dao.ListProgress
import dev.yxuan.commit.data.db.entity.ListItemEntity
import dev.yxuan.commit.domain.Place
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.util.UUID

/**
 * Lists (a commitment of type LIST): entries with a title, notes and a place. They are not todos, so
 * they never reach the Agenda, alarms or recaps. Every write marks rows dirty and calls
 * [listener], so sync uploads it.
 */
class ListRepository(
    db: AppDatabase,
    private val clock: Clock,
    private val listener: DataChangeListener,
) {
    private val dao = db.listDao()

    fun observeItems(commitmentId: String): Flow<List<ListItemEntity>> = dao.observeItems(commitmentId)
    fun observeProgress(): Flow<List<ListProgress>> = dao.observeProgress()
    fun observeForWidget(since: Long): Flow<List<ListItemEntity>> = dao.observeForWidget(since)

    /** Adds an entry at the end of the list ([itemId] null) or updates one. A blank title saves nothing. */
    suspend fun save(itemId: String?, commitmentId: String, title: String, description: String?, place: Place?) {
        if (title.isBlank()) return
        val base = if (itemId == null) {
            ListItemEntity(
                id = UUID.randomUUID().toString(), updatedAt = 0, commitmentId = commitmentId,
                title = "", sortOrder = dao.maxOrder(commitmentId) + 1,
            )
        } else {
            dao.getItem(itemId) ?: return
        }
        val where = place?.takeIf { it.name.isNotBlank() }
        write(
            base.copy(
                title = title.trim(),
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                locationName = where?.name?.trim(),
                locationAddress = where?.address,
                locationLat = where?.lat,
                locationLng = where?.lng,
            )
        )
    }

    suspend fun setDone(itemId: String, done: Boolean) = edit(itemId) { it.copy(doneAt = if (done) clock.millis() else null) }

    suspend fun delete(itemId: String) = edit(itemId) { it.copy(deleted = true) }

    /** Saves [ids] as the new order of those entries, reusing the positions they held between them. */
    suspend fun reorder(commitmentId: String, ids: List<String>) {
        val byId = dao.getItems(commitmentId).associateBy { it.id }
        val moved = ids.mapNotNull { byId[it] }
        val slots = moved.map { it.sortOrder }.sorted()
        val now = clock.millis()
        val changed = moved.zip(slots).mapNotNull { (item, slot) ->
            if (item.sortOrder == slot) null else item.copy(sortOrder = slot, updatedAt = now, dirty = true)
        }
        if (changed.isEmpty()) return
        dao.upsertAll(changed)
        listener.onDataChanged()
    }

    private suspend fun edit(itemId: String, change: (ListItemEntity) -> ListItemEntity) {
        write(change(dao.getItem(itemId) ?: return))
    }

    private suspend fun write(item: ListItemEntity) {
        dao.upsert(item.copy(updatedAt = clock.millis(), dirty = true))
        listener.onDataChanged()
    }
}
