package com.pocketforge.app.editor

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Color

/**
 * Rule-based syntax highlighter. Produces an [AnnotatedString] for a text chunk.
 * Designed to run on a background dispatcher for large files and cache per chunk.
 */
class SyntaxHighlighter(
    private val language: LanguageDef,
    palette: Palette,
) {
    data class Palette(
        val keyword: Color,
        val type: Color,
        val string: Color,
        val number: Color,
        val comment: Color,
        val annotation: Color,
        val tag: Color,
        val default: Color,
        val constant: Color,
    )

    private val kwStyle = SpanStyle(color = palette.keyword, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
    private val typeStyle = SpanStyle(color = palette.type)
    private val stringStyle = SpanStyle(color = palette.string)
    private val numberStyle = SpanStyle(color = palette.number)
    private val commentStyle = SpanStyle(color = palette.comment, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
    private val annotationStyle = SpanStyle(color = palette.annotation)
    private val tagStyle = SpanStyle(color = palette.tag)

    data class Span(val start: Int, val end: Int, val style: SpanStyle)

    /** Tokenizes [text] into style spans. O(n * rules). */
    fun spans(text: String): List<Span> {
        if (text.isEmpty()) return emptyList()
        val spans = mutableListOf<Span>()
        val commentRanges = mutableListOf<IntRange>()

        language.blockComment?.let { (open, close) ->
            var idx = 0
            while (idx < text.length) {
                val s = text.indexOf(open, idx)
                if (s < 0) break
                val e = text.indexOf(close, s + open.length)
                val end = if (e < 0) text.length else e + close.length
                commentRanges += s until end
                spans += Span(s, end, commentStyle)
                idx = end
            }
        }
        language.lineComment?.let { lc ->
            var searchFrom = 0
            while (true) {
                val idx = text.indexOf(lc, searchFrom)
                if (idx < 0) break
                val lineStartOk = idx == 0 || text[idx - 1] != '\\'
                if (lineStartOk && commentRanges.none { idx in it }) {
                    var end = text.indexOf('\n', idx)
                    if (end < 0) end = text.length
                    commentRanges += idx until end
                    spans += Span(idx, end, commentStyle)
                    searchFrom = end
                } else {
                    searchFrom = idx + lc.length
                }
            }
        }

        fun inComment(pos: Int) = commentRanges.any { pos in it }

        // strings
        for (regex in language.strings) {
            regex.findAll(text).forEach { m ->
                if (!inComment(m.range.first)) spans += Span(m.range.first, m.range.last + 1, stringStyle)
            }
        }
        // numbers
        language.numbers.findAll(text).forEach { m ->
            if (!inComment(m.range.first)) spans += Span(m.range.first, m.range.last + 1, numberStyle)
        }
        // annotations
        language.annotations?.findAll(text)?.forEach { m ->
            if (!inComment(m.range.first)) spans += Span(m.range.first, m.range.last + 1, annotationStyle)
        }
        // markup tags
        language.markupTags?.findAll(text)?.forEach { m ->
            if (!inComment(m.range.first)) spans += Span(m.range.first, m.range.last + 1, tagStyle)
        }
        // keywords + types (word boundaries)
        if (language.keywords.isNotEmpty() || language.types.isNotEmpty()) {
            val word = Regex("""[A-Za-z_@][A-Za-z0-9_@!]*""")
            word.findAll(text).forEach { m ->
                val pos = m.range.first
                if (inComment(pos)) return@forEach
                val w = m.value
                when {
                    w in language.keywords -> spans += Span(pos, m.range.last + 1, kwStyle)
                    w in language.types -> spans += Span(pos, m.range.last + 1, typeStyle)
                }
            }
        }
        return spans
    }

    /** Highlights [text]; styles are overlaid via addStyle (no text duplication). */
    fun annotate(text: String, defaultColor: Color): androidx.compose.ui.text.AnnotatedString {
        val spans = spans(text)
        return buildAnnotatedString {
            append(text)
            addStyle(SpanStyle(color = defaultColor), 0, text.length)
            for (s in spans.sortedBy { it.start }) {
                if (s.start in 0 until text.length && s.end <= text.length && s.start < s.end) {
                    addStyle(s.style, s.start, s.end)
                }
            }
        }
    }

    companion object {
        fun defaultPalette(dark: Boolean): Palette = if (dark) Palette(
            keyword = Color(0xFFC792EA),
            type = Color(0xFF82AAFF),
            string = Color(0xFFC3E88D),
            number = Color(0xFFF78C6C),
            comment = Color(0xFF5B6478),
            annotation = Color(0xFFFFCB6B),
            tag = Color(0xFFFF5869),
            default = Color(0xFFD6DBE5),
            constant = Color(0xFFF07178),
        ) else Palette(
            keyword = Color(0xFF7C4DFF),
            type = Color(0xFF1565C0),
            string = Color(0xFF2E7D32),
            number = Color(0xFFD84315),
            comment = Color(0xFF78909C),
            annotation = Color(0xFFB26A00),
            tag = Color(0xFFC2185B),
            default = Color(0xFF263238),
            constant = Color(0xFF8E24AA),
        )
    }
}
