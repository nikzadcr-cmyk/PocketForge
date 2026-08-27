package com.pocketforge.app.editor

/**
 * Document state + editing operations for the code editor (spec §12):
 * undo/redo history, auto-indent, bracket auto-close, find/replace, goto-line.
 * Pure Kotlin — fully unit-testable (spec §75).
 */
class EditorEngine(
    initialText: String = "",
    private val language: LanguageDef = LanguageDef.PLAIN,
    private val autoIndent: Boolean = true,
    private val autoCloseBrackets: Boolean = true,
) {
    data class Snapshot(val text: String, val selectionStart: Int, val selectionEnd: Int)

    private val history = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private val MAX_HISTORY = 200

    var text: String = initialText
        private set

    var selectionStart: Int = 0
        private set

    var selectionEnd: Int = 0
        private set

    private fun pushHistory(prev: Snapshot) {
        history.addLast(prev)
        while (history.size > MAX_HISTORY) history.removeFirst()
        redoStack.clear()
    }

    fun snapshot(): Snapshot = Snapshot(text, selectionStart, selectionEnd)

    fun replaceSelection(newText: String, label: String = "edit") {
        val prev = snapshot()
        val s = selectionStart.coerceIn(0, text.length)
        val e = selectionEnd.coerceIn(s, text.length)
        val sb = StringBuilder(text)
        sb.replace(s, e, newText)
        text = sb.toString()
        selectionStart = s + newText.length
        selectionEnd = selectionStart
        pushHistory(prev)
    }

    fun setAllText(newText: String, moveCursorToEnd: Boolean = false) {
        val prev = snapshot()
        text = newText
        val pos = if (moveCursorToEnd) newText.length else selectionStart.coerceAtMost(newText.length)
        selectionStart = pos
        selectionEnd = pos
        pushHistory(prev)
    }

    fun undo(): Boolean {
        val prev = history.removeLastOrNull() ?: return false
        redoStack.addLast(snapshot())
        text = prev.text
        selectionStart = prev.selectionStart.coerceAtMost(text.length)
        selectionEnd = prev.selectionEnd.coerceAtMost(text.length)
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        history.addLast(snapshot())
        text = next.text
        selectionStart = next.selectionStart.coerceAtMost(text.length)
        selectionEnd = next.selectionEnd.coerceAtMost(text.length)
        return true
    }

    fun canUndo(): Boolean = history.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun updateSelection(start: Int, end: Int) {
        selectionStart = start.coerceIn(0, text.length)
        selectionEnd = end.coerceIn(selectionStart, text.length)
    }

    // ---------- smart typing ----------

    /** Returns closing char to auto-insert, or null (e.g. '(' -> ')'). */
    private fun closingFor(c: Char): Char? = when (c) {
        '(' -> ')'
        '[' -> ']'
        '{' -> '}'
        '"' -> '"'
        '\'' -> '\''
        '`' -> '`'
        else -> null
    }

    /**
     * Handles a typed character with auto-indent and bracket auto-close.
     * Call replaceSelection() externally when this returns a non-null insertion.
     */
    fun onType(typed: Char): String? {
        if (autoCloseBrackets) {
            closingFor(typed)?.let { closer ->
                // typing a closer that matches the next char = skip over
                if (typed == closer && selectionStart < text.length && text[selectionStart] == closer) {
                    selectionStart += 1
                    selectionEnd = selectionStart
                    return ""
                }
                return "$typed$closer"
            }
        }
        if (typed == '\n' && autoIndent) {
            val lineStart = text.lastIndexOf('\n', (selectionStart - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
            val currentLine = text.substring(lineStart, selectionStart.coerceAtLeast(lineStart))
            val indent = currentLine.takeWhile { it == ' ' || it == '\t' }
            val opensBlock = currentLine.trimEnd().let {
                it.endsWith('{') || it.endsWith(":") ||
                        (language.id == "c" || language.id == "cpp" || language.id == "java" || language.id == "javascript" || language.id == "typescript" || language.id == "kotlin") && it.endsWith('{')
            }
            val extra = if (opensBlock) "    " else ""
            return "\n$indent$extra"
        }
        return null
    }

    // ---------- find & replace ----------

    data class Match(val start: Int, val end: Int)

    fun findMatches(query: String, caseSensitive: Boolean = false, regex: Boolean = false, wholeWord: Boolean = false): List<Match> {
        if (query.isEmpty()) return emptyList()
        val pattern = try {
            val body = if (regex) query else Regex.escape(query)
            val wrapped = if (wholeWord) "\\b(?:$body)\\b" else body
            Regex(wrapped, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
        } catch (_: Exception) {
            return emptyList()
        }
        return pattern.findAll(text).map { Match(it.range.first, it.range.last + 1) }.toList()
    }

    fun replaceAll(query: String, replacement: String, caseSensitive: Boolean = false, regex: Boolean = false): Int {
        val matches = findMatches(query, caseSensitive, regex)
        if (matches.isEmpty()) return 0
        val sb = StringBuilder()
        var cursor = 0
        for (m in matches) {
            sb.append(text, cursor, m.start)
            if (regex) {
                sb.append(replacement)
            } else {
                sb.append(replacement)
            }
            cursor = m.end
        }
        sb.append(text.substring(cursor))
        val prev = snapshot()
        text = sb.toString()
        selectionStart = prev.selectionStart.coerceAtMost(text.length)
        selectionEnd = selectionStart
        pushHistory(prev)
        return matches.size
    }

    fun replaceCurrent(match: Match, replacement: String) {
        val prev = snapshot()
        text = StringBuilder(text).replace(match.start, match.end, replacement).toString()
        selectionStart = match.start + replacement.length
        selectionEnd = selectionStart
        pushHistory(prev)
    }

    // ---------- goto ----------

    /** Character offset of 1-based [line]. */
    fun offsetOfLine(line: Int): Int {
        var currentLine = 1
        var i = 0
        while (i < text.length && currentLine < line) {
            if (text[i] == '\n') currentLine++
            i++
        }
        return i
    }

    fun lineCount(): Int = text.count { it == '\n' } + 1

    fun currentLine(): Int {
        var line = 1
        for (i in 0 until selectionStart.coerceAtMost(text.length)) {
            if (text[i] == '\n') line++
        }
        return line
    }
}
