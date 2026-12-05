package dev.yxuan.commit.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class ShownEntriesTest {
    private fun entry(id: String, done: Boolean = false) = WidgetEntry(id, id, null, done)

    @Test
    fun hidesDoneEntries() {
        assertEquals(listOf("b"), shownEntries(listOf(entry("a", done = true), entry("b")), emptyMap()).map { it.id })
    }

    @Test
    fun keepsARowTickedHereWhereItWas() {
        val entries = listOf(entry("a"), entry("b", done = true), entry("c"))
        assertEquals(listOf("a", "b", "c"), shownEntries(entries, mapOf("b" to 1)).map { it.id })
    }

    @Test
    fun hidesAStaleOpenCopyOfATickedRow() {
        // The tab state is saved before the database has caught up.
        assertEquals(listOf("a"), shownEntries(listOf(entry("a"), entry("b")), mapOf("b" to 1)).map { it.id })
    }
}
