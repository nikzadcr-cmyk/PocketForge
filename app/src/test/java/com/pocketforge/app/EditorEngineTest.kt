package com.pocketforge.app

import com.google.common.truth.Truth.assertThat
import com.pocketforge.app.editor.EditorEngine
import com.pocketforge.app.editor.LanguageDef
import org.junit.Test

class EditorEngineTest {

    private fun engine(text: String = "", lang: LanguageDef = LanguageDef.KOTLIN) =
        EditorEngine(initialText = text, language = lang, autoIndent = true, autoCloseBrackets = true)

    @Test
    fun `undo restores previous text`() {
        val e = engine("hello")
        e.updateSelection(5, 5)
        e.replaceSelection(" world")
        assertThat(e.text).isEqualTo("hello world")
        e.undo()
        assertThat(e.text).isEqualTo("hello")
    }

    @Test
    fun `redo reapplies undone change`() {
        val e = engine("abc")
        e.updateSelection(3, 3)
        e.replaceSelection("def")
        e.undo()
        assertThat(e.canRedo()).isTrue()
        e.redo()
        assertThat(e.text).isEqualTo("abcdef")
    }

    @Test
    fun `find matches with case sensitivity`() {
        val e = engine("Foo foo FOO")
        assertThat(e.findMatches("foo", caseSensitive = false)).hasSize(3)
        assertThat(e.findMatches("foo", caseSensitive = true)).hasSize(1)
    }

    @Test
    fun `replaceAll updates text and history`() {
        val e = engine("one two one")
        val n = e.replaceAll("one", "1")
        assertThat(n).isEqualTo(2)
        assertThat(e.text).isEqualTo("1 two 1")
        e.undo()
        assertThat(e.text).isEqualTo("one two one")
    }

    @Test
    fun `auto close bracket inserts pair`() {
        val e = engine("fun a")
        e.updateSelection(5, 5)
        val insert = e.onType('(')
        assertThat(insert).isEqualTo("()")
    }

    @Test
    fun `auto indent keeps indentation and adds after brace`() {
        val e = engine("    if (x) {")
        e.updateSelection(e.text.length, e.text.length)
        val insert = e.onType('\n')
        assertThat(insert).isEqualTo("\n        ")
    }

    @Test
    fun `offsetOfLine maps lines`() {
        val e = engine("a\nb\nc")
        assertThat(e.offsetOfLine(1)).isEqualTo(0)
        assertThat(e.offsetOfLine(2)).isEqualTo(2)
        assertThat(e.offsetOfLine(3)).isEqualTo(4)
        assertThat(e.lineCount()).isEqualTo(3)
    }

    @Test
    fun `replaceSelection honors selection range`() {
        val e = engine("hello world")
        e.updateSelection(0, 5)
        e.replaceSelection("goodbye")
        assertThat(e.text).isEqualTo("goodbye world")
        assertThat(e.selectionStart).isEqualTo(7)
    }
}
