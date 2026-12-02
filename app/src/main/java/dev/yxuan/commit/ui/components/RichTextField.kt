package dev.yxuan.commit.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.yxuan.commit.domain.RichText
import dev.yxuan.commit.ui.theme.Commit

/**
 * A multi-line field for lightly formatted text (see [RichText]): bold, italic, underline,
 * strikethrough, headings and lists. The formatting shows as you type, with its marks drawn faint.
 * Format with the bar under the field (shown while it's focused) or from the menu that opens when
 * you hold a word.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RichTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    minLines: Int = 2,
) {
    val c = Commit.colors
    val t = Commit.type
    // The selection lives here; the caller only stores the text.
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    if (field.text != value) field = field.copy(text = value, selection = TextRange(field.selection.end.coerceAtMost(value.length)))
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val marker = c.muted.copy(alpha = 0.55f)
    val transformation = remember(c.muted, marker) { RichTransformation(c.muted, marker) }

    fun apply(edit: RichText.Edit) {
        field = TextFieldValue(edit.text, TextRange(edit.start, edit.end))
        onValueChange(edit.text)
    }
    fun toggle(style: RichText.Inline) = apply(RichText.toggle(field.text, field.selection.min, field.selection.max, style))
    fun toggle(style: RichText.Line) = apply(RichText.toggle(field.text, field.selection.min, field.selection.max, style))

    Column(modifier) {
        if (label != null) FieldLabel(label)
        BasicTextField(
            value = field,
            onValueChange = { next ->
                field = next
                if (next.text != value) onValueChange(next.text)
            },
            minLines = minLines,
            textStyle = t.body.copy(color = c.ink),
            cursorBrush = SolidColor(c.ink),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            visualTransformation = transformation,
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                // Hold a word: the formats join Copy, Paste and the rest in the text menu.
                .appendTextContextMenuComponents {
                    separator()
                    RichText.Inline.entries.forEach { s -> item(key = s, label = s.label) { toggle(s); close() } }
                    RichText.Line.entries.forEach { s -> item(key = s, label = s.label) { toggle(s); close() } }
                },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(Commit.shapes.field))
                        .background(c.fill)
                        .then(if (focused) Modifier.border(2.dp, c.ink, RoundedCornerShape(Commit.shapes.field)) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (field.text.isEmpty() && placeholder != null) Text(placeholder, style = t.body, color = c.muted)
                    inner()
                }
            },
        )
        if (focused) {
            val sel = field.selection
            Row(
                Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RichText.Inline.entries.forEach { s ->
                    FormatButton(s.label, inlineGlyph(s), RichText.isActive(field.text, sel.min, sel.max, s)) { toggle(s) }
                }
                RichText.Line.entries.forEach { s ->
                    FormatButton(s.label, lineGlyph(s), lineActive(field.text, sel.min, s)) { toggle(s) }
                }
            }
        }
    }
}

/** "B" in bold, "I" in italic and so on, so each button looks like what it does. */
private fun inlineGlyph(s: RichText.Inline): AnnotatedString = when (s) {
    RichText.Inline.BOLD -> AnnotatedString("B", SpanStyle(fontWeight = FontWeight.Black))
    RichText.Inline.ITALIC -> AnnotatedString("I", SpanStyle(fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium))
    RichText.Inline.UNDERLINE -> AnnotatedString("U", SpanStyle(textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium))
    RichText.Inline.STRIKE -> AnnotatedString("S", SpanStyle(textDecoration = TextDecoration.LineThrough, fontWeight = FontWeight.Medium))
}

private fun lineGlyph(s: RichText.Line): AnnotatedString = when (s) {
    RichText.Line.HEADING -> AnnotatedString("H", SpanStyle(fontWeight = FontWeight.Black))
    RichText.Line.BULLET -> AnnotatedString("•", SpanStyle(fontWeight = FontWeight.Black))
}

private fun lineActive(text: String, cursor: Int, s: RichText.Line): Boolean {
    val start = text.lastIndexOf('\n', cursor - 1) + 1
    return text.startsWith(s.prefix, start)
}

/** A 40 dp square letter button; ink-filled while its format is on at the cursor. */
@Composable
private fun FormatButton(label: String, glyph: AnnotatedString, on: Boolean, onClick: () -> Unit) {
    val c = Commit.colors
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (on) c.ink else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = Commit.type.body.copy(fontSize = 17.sp), color = if (on) c.onInk else c.muted)
    }
}

/**
 * Shows the formatting while editing. The text keeps every character (marks drawn faint, list
 * dashes drawn as "•"), so positions map one to one and the cursor never jumps.
 */
private class RichTransformation(private val muted: Color, private val marker: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val ranges = RichText.parse(raw)
        val chars = raw.toCharArray()
        ranges.filter { it.mark == RichText.Mark.BULLET }.forEach { chars[it.start] = '•' }
        val styled = buildAnnotatedString {
            append(String(chars))
            for (r in ranges) {
                if (r.start >= r.end) continue
                val style = when (r.mark) {
                    RichText.Mark.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    RichText.Mark.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    RichText.Mark.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
                    RichText.Mark.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    RichText.Mark.HEADING -> SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    RichText.Mark.BULLET -> SpanStyle(color = muted, fontWeight = FontWeight.Bold)
                    RichText.Mark.MARKER -> SpanStyle(color = marker, fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, textDecoration = TextDecoration.None)
                }
                addStyle(style, r.start, r.end)
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is RichTransformation && other.muted == muted && other.marker == marker
    override fun hashCode() = 31 * muted.hashCode() + marker.hashCode()
}
