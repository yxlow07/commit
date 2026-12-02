package dev.yxuan.commit.domain

/**
 * Light formatting for todo descriptions, stored as plain text with Markdown-style marks so it
 * stays readable anywhere (notifications, the database, older app versions) and syncs as-is:
 *
 * - `**bold**`, `*italic*`, `++underline++`, `~~strikethrough~~` inside a line
 * - `# heading` and `- list item` at the start of a line
 *
 * Marks only count when they hug text (`**a**`, not `** a **`), so "C++ and C++" stays plain.
 * The web has the same rules in `web/lib/domain/richtext.ts`.
 */
object RichText {
    enum class Inline(val marker: String, val label: String) {
        BOLD("**", "Bold"), ITALIC("*", "Italic"), UNDERLINE("++", "Underline"), STRIKE("~~", "Strikethrough"),
    }

    enum class Line(val prefix: String, val label: String) { HEADING("# ", "Heading"), BULLET("- ", "List") }

    enum class Mark { BOLD, ITALIC, UNDERLINE, STRIKE, HEADING, BULLET, MARKER }

    /** A styled stretch of the text: [start, end). BULLET covers just the "-"; MARKER covers formatting marks. */
    data class Range(val start: Int, val end: Int, val mark: Mark)

    /** Text and selection after a formatting change. */
    data class Edit(val text: String, val start: Int, val end: Int)

    // Content must start and end with a non-space; `.+?` keeps each match as short as possible.
    private val bold = Regex("""\*\*(?=\S)(.+?)(?<=\S)\*\*""")
    private val italic = Regex("""(?<![*\\])\*(?=[^\s*])(.+?)(?<=[^\s*])\*(?!\*)""")
    private val underline = Regex("""\+\+(?=\S)(.+?)(?<=\S)\+\+""")
    private val strike = Regex("""~~(?=\S)(.+?)(?<=\S)~~""")

    /** Every styled range in [text], marks included (as MARKER ranges). */
    fun parse(text: String): List<Range> {
        val out = mutableListOf<Range>()
        var lineStart = 0
        for (line in text.split('\n')) {
            parseLine(line, lineStart, out)
            lineStart += line.length + 1
        }
        return out
    }

    private fun parseLine(line: String, at: Int, out: MutableList<Range>) {
        var body = 0
        when {
            line.startsWith(Line.HEADING.prefix) -> {
                out += Range(at, at + 2, Mark.MARKER)
                out += Range(at, at + line.length, Mark.HEADING)
                body = 2
            }
            line.startsWith(Line.BULLET.prefix) -> {
                out += Range(at, at + 1, Mark.BULLET)
                body = 2
            }
        }
        val rest = line.substring(body)
        val base = at + body
        fun scan(regex: Regex, mark: Mark, source: String, width: Int) {
            for (m in regex.findAll(source)) {
                val s = base + m.range.first
                val e = base + m.range.last + 1
                out += Range(s, s + width, Mark.MARKER)
                out += Range(e - width, e, Mark.MARKER)
                out += Range(s + width, e - width, mark)
            }
        }
        scan(bold, Mark.BOLD, rest, 2)
        // Italic looks at a copy with the bold marks blanked, so "**" never reads as two italic marks.
        scan(italic, Mark.ITALIC, bold.replace(rest) { "\u0000\u0000" + it.groupValues[1] + "\u0000\u0000" }, 1)
        scan(underline, Mark.UNDERLINE, rest, 2)
        scan(strike, Mark.STRIKE, rest, 2)
    }

    /** The text without marks, list dashes as "•": for one-line previews. */
    fun plain(text: String): String {
        val drop = parse(text).filter { it.mark == Mark.MARKER }.flatMap { (it.start until it.end).toList() }.toSet()
        val sb = StringBuilder()
        val bullets = parse(text).filter { it.mark == Mark.BULLET }.map { it.start }.toSet()
        text.forEachIndexed { i, ch -> if (i in bullets) sb.append('•') else if (i !in drop) sb.append(ch) }
        return sb.toString()
    }

    /** Whether the selection [start, end) is already wrapped in [style] (marks just outside it). */
    fun isActive(text: String, start: Int, end: Int, style: Inline): Boolean {
        val (s, e) = wordAt(text, start, end)
        return wrapped(text, s, e, style) != null || selectedWithMarks(text, s, e, style)
    }

    /**
     * Turns [style] on or off for the selection. With no selection it uses the word at the cursor,
     * or, between words, inserts an empty pair with the cursor inside.
     */
    fun toggle(text: String, start: Int, end: Int, style: Inline): Edit {
        val m = style.marker
        val (s0, e0) = wordAt(text, start, end)
        // The marks are inside the selection ("**word**" selected): take them off.
        if (selectedWithMarks(text, s0, e0, style)) {
            val inner = text.substring(s0 + m.length, e0 - m.length)
            return Edit(text.substring(0, s0) + inner + text.substring(e0), s0, s0 + inner.length)
        }
        // The marks are just outside it: take them off.
        wrapped(text, s0, e0, style)?.let { (before, after) ->
            val t = text.substring(0, before) + text.substring(before + m.length, after) + text.substring(after + m.length)
            return Edit(t, s0 - m.length, e0 - m.length)
        }
        if (s0 == e0) {
            return Edit(text.substring(0, s0) + m + m + text.substring(s0), s0 + m.length, s0 + m.length)
        }
        // Marks hug the text, so leave spaces at the ends of the selection outside them.
        var s = s0
        var e = e0
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (s == e) return Edit(text, start, end)
        val t = text.substring(0, s) + m + text.substring(s, e) + m + text.substring(e)
        return Edit(t, s + m.length, e + m.length)
    }

    /**
     * Turns a line style on or off for every line the selection touches: off when all of them
     * already have it, otherwise on (replacing the other line style where there is one).
     */
    fun toggle(text: String, start: Int, end: Int, style: Line): Edit {
        val s0 = minOf(start, end)
        val e0 = maxOf(start, end)
        val firstLine = text.lastIndexOf('\n', s0 - 1) + 1
        val lastEnd = text.indexOf('\n', e0).let { if (it < 0) text.length else it }
        val lines = text.substring(firstLine, lastEnd).split('\n')
        val allOn = lines.all { it.startsWith(style.prefix) }
        // Each changed line: where it started in the old text, and how much its prefix grew.
        val changes = mutableListOf<Pair<Int, Int>>()
        var at = firstLine
        val changed = lines.map { line ->
            val current = Line.entries.firstOrNull { line.startsWith(it.prefix) }
            val stripped = current?.let { line.removePrefix(it.prefix) } ?: line
            val next = if (allOn) stripped else style.prefix + stripped
            changes += at to (next.length - line.length)
            at += line.length + 1
            next
        }
        val t = text.substring(0, firstLine) + changed.joinToString("\n") + text.substring(lastEnd)
        fun map(p: Int): Int {
            var shift = 0
            for ((lineAt, delta) in changes) {
                if (p < lineAt) break
                if (p - lineAt < -delta) return lineAt + shift // inside a removed prefix: the line's start
                shift += delta
            }
            return p + shift
        }
        return Edit(t, map(s0).coerceIn(0, t.length), map(e0).coerceIn(0, t.length))
    }

    /** With an empty selection, the word around the cursor; otherwise the selection. */
    private fun wordAt(text: String, start: Int, end: Int): Pair<Int, Int> {
        if (start != end) return minOf(start, end) to maxOf(start, end)
        var s = start
        var e = start
        while (s > 0 && text[s - 1].isLetterOrDigit()) s--
        while (e < text.length && text[e].isLetterOrDigit()) e++
        return s to e
    }

    private fun selectedWithMarks(text: String, s: Int, e: Int, style: Inline): Boolean {
        val m = style.marker
        if (e - s < m.length * 2 + 1) return false
        val sel = text.substring(s, e)
        if (!sel.startsWith(m) || !sel.endsWith(m)) return false
        // A selected "**x**" is bold, not italic.
        if (style == Inline.ITALIC) return run(sel, 0, +1) % 2 == 1 && run(sel, sel.length - 1, -1) % 2 == 1
        return true
    }

    /** Where the marks around [s, e) start, if the selection is wrapped in [style]. */
    private fun wrapped(text: String, s: Int, e: Int, style: Inline): Pair<Int, Int>? {
        val m = style.marker
        if (s < m.length || e + m.length > text.length) return null
        if (style == Inline.BOLD || style == Inline.ITALIC) {
            val before = run(text, s - 1, -1)
            val after = run(text, e, +1)
            val on = if (style == Inline.BOLD) before >= 2 && after >= 2 else before % 2 == 1 && after % 2 == 1
            return if (on) (s - m.length) to e else null
        }
        return if (text.startsWith(m, s - m.length) && text.startsWith(m, e)) (s - m.length) to e else null
    }

    /** How many '*' in a row from [i] going in [dir]. */
    private fun run(text: String, i: Int, dir: Int): Int {
        var n = 0
        var j = i
        while (j in text.indices && text[j] == '*') { n++; j += dir }
        return n
    }
}
