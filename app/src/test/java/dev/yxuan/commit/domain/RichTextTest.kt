package dev.yxuan.commit.domain

import dev.yxuan.commit.domain.RichText.Inline
import dev.yxuan.commit.domain.RichText.Line
import dev.yxuan.commit.domain.RichText.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextTest {
    private fun styled(text: String, mark: Mark) =
        RichText.parse(text).filter { it.mark == mark }.map { text.substring(it.start, it.end) }

    @Test
    fun parsesInlineStyles() {
        val t = "a **bold** b *it* c ++under++ d ~~gone~~"
        assertEquals(listOf("bold"), styled(t, Mark.BOLD))
        assertEquals(listOf("it"), styled(t, Mark.ITALIC))
        assertEquals(listOf("under"), styled(t, Mark.UNDERLINE))
        assertEquals(listOf("gone"), styled(t, Mark.STRIKE))
    }

    @Test
    fun boldMarksAreNotItalicAndNestingWorks() {
        assertEquals(emptyList<String>(), styled("**bold**", Mark.ITALIC))
        val t = "**a *b* c**"
        assertEquals(listOf("a *b* c"), styled(t, Mark.BOLD))
        assertEquals(listOf("b"), styled(t, Mark.ITALIC))
    }

    @Test
    fun marksMustHugText() {
        assertEquals(emptyList<String>(), styled("C++ and C++", Mark.UNDERLINE))
        assertEquals(emptyList<String>(), styled("2 * 3 * 4", Mark.ITALIC))
        assertEquals(emptyList<String>(), styled("** loose **", Mark.BOLD))
    }

    @Test
    fun parsesLineStyles() {
        val t = "# Plan\n- eggs\n-not a list"
        assertEquals(listOf("# Plan"), styled(t, Mark.HEADING))
        assertEquals(listOf("-"), styled(t, Mark.BULLET))
    }

    @Test
    fun plainDropsMarks() {
        assertEquals("Plan", RichText.plain("# Plan"))
        assertEquals("• buy **x", RichText.plain("- buy **x"))
        assertEquals("read this now", RichText.plain("read **this** *now*"))
    }

    @Test
    fun toggleWrapsAndUnwrapsSelection() {
        val on = RichText.toggle("read this now", 5, 9, Inline.BOLD)
        assertEquals(RichText.Edit("read **this** now", 7, 11), on)
        assertTrue(RichText.isActive(on.text, on.start, on.end, Inline.BOLD))
        assertEquals(RichText.Edit("read this now", 5, 9), RichText.toggle(on.text, on.start, on.end, Inline.BOLD))
        // Selected together with its marks.
        assertEquals(RichText.Edit("read this now", 5, 9), RichText.toggle("read **this** now", 5, 13, Inline.BOLD))
    }

    @Test
    fun toggleUsesTheWordAtTheCursorAndKeepsSpacesOutside() {
        assertEquals(RichText.Edit("read *this* now", 6, 10), RichText.toggle("read this now", 7, 7, Inline.ITALIC))
        assertEquals(RichText.Edit("read ++this++ now", 7, 11), RichText.toggle("read this now", 4, 10, Inline.UNDERLINE))
        // Between words: an empty pair with the cursor inside.
        assertEquals(RichText.Edit("a ~~~~ b", 4, 4), RichText.toggle("a  b", 2, 2, Inline.STRIKE))
    }

    @Test
    fun boldAndItalicStack() {
        val bold = RichText.toggle("x", 0, 1, Inline.BOLD)
        val both = RichText.toggle(bold.text, bold.start, bold.end, Inline.ITALIC)
        assertEquals("***x***", both.text)
        assertTrue(RichText.isActive(both.text, both.start, both.end, Inline.BOLD))
        assertTrue(RichText.isActive(both.text, both.start, both.end, Inline.ITALIC))
        assertEquals("**x**", RichText.toggle(both.text, both.start, both.end, Inline.ITALIC).text)
        assertEquals("*x*", RichText.toggle(both.text, both.start, both.end, Inline.BOLD).text)
        assertFalse(RichText.isActive("**x**", 2, 3, Inline.ITALIC))
    }

    @Test
    fun toggleLineStyles() {
        val h = RichText.toggle("plan\neggs", 1, 1, Line.HEADING)
        assertEquals(RichText.Edit("# plan\neggs", 3, 3), h)
        assertEquals(RichText.Edit("plan\neggs", 1, 1), RichText.toggle(h.text, h.start, h.end, Line.HEADING))
        // Several lines at once; a heading becomes a list item rather than both.
        assertEquals("- plan\n- eggs", RichText.toggle("# plan\neggs", 0, 11, Line.BULLET).text)
        // A cursor inside a removed prefix lands at the line's start.
        assertEquals(RichText.Edit("eggs", 0, 0), RichText.toggle("- eggs", 1, 1, Line.BULLET))
    }
}
