package dev.yxuan.commit.domain

import dev.yxuan.commit.data.db.entity.CollectionItemEntity
import dev.yxuan.commit.data.db.entity.CollectionSort

/** Group sort orders: the label shown in the sort menu and the order each one gives. */
object CollectionSorting {
    fun label(sort: CollectionSort): String = when (sort) {
        CollectionSort.MANUAL -> "Manual"
        CollectionSort.NAME -> "Name A–Z"
        CollectionSort.MISSING_FIRST -> "Missing first"
        CollectionSort.COLLECTED_FIRST -> "Collected first"
        CollectionSort.NEWEST -> "Newest"
    }

    private val byName = compareBy<CollectionItemEntity, String>(String.CASE_INSENSITIVE_ORDER) { it.name.orEmpty() }
    private val manual = compareBy<CollectionItemEntity>({ it.sortOrder }, { it.createdAt })

    /** The order [sort] gives on its own, without a tiebreak; null for manual. */
    private fun primary(sort: CollectionSort): Comparator<CollectionItemEntity>? = when (sort) {
        CollectionSort.MANUAL -> null
        // Unnamed (photo-only) items go last.
        CollectionSort.NAME -> compareBy<CollectionItemEntity> { it.name.isNullOrBlank() }.then(byName)
        CollectionSort.MISSING_FIRST -> compareBy { it.collected }
        CollectionSort.COLLECTED_FIRST -> compareBy { !it.collected }
        CollectionSort.NEWEST -> compareByDescending { it.createdAt }
    }

    /** Items in [sort] order; ties fall back to manual order so the list never jumps around. */
    fun sorted(items: List<CollectionItemEntity>, sort: CollectionSort): List<CollectionItemEntity> =
        items.sortedWith(primary(sort)?.then(manual) ?: manual)

    /**
     * Every item in one list, for the ungrouped view. Manual order is the groups in their order,
     * each in its own manual order; other sorts reorder that list, and since the sort is stable,
     * ties keep it.
     */
    fun flat(groups: List<Pair<String, List<CollectionItemEntity>>>, sort: CollectionSort): List<CollectionItemEntity> {
        val base = groups.flatMap { (_, items) -> items.sortedWith(manual) }
        return primary(sort)?.let { base.sortedWith(it) } ?: base
    }

    /**
     * Whether a search matches: every word of [query] appears in the item's name or its group's
     * name, ignoring case. "ultra white" finds "Ultra White" in any group, and "juice mango"
     * finds "Mango Loco" in the Juice group. A blank query matches everything.
     */
    fun matches(query: String, itemName: String?, groupName: String): Boolean {
        val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val text = itemName.orEmpty() + " " + groupName
        return words.all { text.contains(it, ignoreCase = true) }
    }
}
