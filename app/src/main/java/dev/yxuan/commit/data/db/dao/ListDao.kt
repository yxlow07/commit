package dev.yxuan.commit.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.yxuan.commit.data.db.entity.ListItemEntity
import kotlinx.coroutines.flow.Flow

/** "3 to go" for a list commitment, for the Groups tab. */
data class ListProgress(val commitmentId: String, val open: Int, val total: Int)

@Dao
interface ListDao {
    @Query("SELECT * FROM list_items WHERE commitment_id = :commitmentId AND deleted = 0 ORDER BY sort_order, id")
    fun observeItems(commitmentId: String): Flow<List<ListItemEntity>>

    @Query("SELECT * FROM list_items WHERE commitment_id = :commitmentId AND deleted = 0 ORDER BY sort_order, id")
    suspend fun getItems(commitmentId: String): List<ListItemEntity>

    /** Entries of every list that is a widget tab: the open ones, and those ticked after [since]. */
    @Query(
        "SELECT i.* FROM list_items i JOIN commitments c ON c.id = i.commitment_id " +
            "WHERE i.deleted = 0 AND c.deleted = 0 AND c.archived = 0 AND c.show_in_widget = 1 " +
            "AND (i.done_at IS NULL OR i.done_at > :since) ORDER BY i.sort_order, i.id"
    )
    fun observeForWidget(since: Long): Flow<List<ListItemEntity>>

    @Query("SELECT * FROM list_items WHERE id = :id")
    suspend fun getItem(id: String): ListItemEntity?

    @Query(
        "SELECT commitment_id AS commitmentId, SUM(done_at IS NULL) AS open, COUNT(*) AS total " +
            "FROM list_items WHERE deleted = 0 GROUP BY commitment_id"
    )
    fun observeProgress(): Flow<List<ListProgress>>

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM list_items WHERE commitment_id = :commitmentId")
    suspend fun maxOrder(commitmentId: String): Int

    @Upsert
    suspend fun upsert(item: ListItemEntity)

    @Upsert
    suspend fun upsertAll(items: List<ListItemEntity>)
}
