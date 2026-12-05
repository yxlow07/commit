package dev.yxuan.commit.data.db.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * One entry on a list (a commitment of type LIST): a shopping item, a place to go, a bucket-list
 * wish. Like a todo without any time: no due date, recurrence or reminders, but it may have a place.
 */
@Entity(
    tableName = "list_items",
    indices = [Index(value = ["user_id", "updated_at"]), Index(value = ["commitment_id"])],
)
data class ListItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "user_id") val userId: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    /** Phone-only: changed locally and not pushed yet. */
    @ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @ColumnInfo(name = "commitment_id") val commitmentId: String,
    val title: String,
    /** Optional formatted notes (see domain/RichText); null when empty. */
    val description: String? = null,
    /** Set when ticked off; only used to show and order the Done tab. */
    @ColumnInfo(name = "done_at") val doneAt: Long? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    /** The place as typed or picked; null when the entry has none. */
    @ColumnInfo(name = "location_name") val locationName: String? = null,
    /** Street, city and country of a picked suggestion. */
    @ColumnInfo(name = "location_address") val locationAddress: String? = null,
    @ColumnInfo(name = "location_lat") val locationLat: Double? = null,
    @ColumnInfo(name = "location_lng") val locationLng: Double? = null,
)
