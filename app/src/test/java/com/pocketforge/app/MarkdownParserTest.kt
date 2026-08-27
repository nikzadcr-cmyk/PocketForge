package com.pocketforge.app

import com.google.common.truth.Truth.assertThat
import com.pocketforge.app.ui.components.MarkdownParser
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parses fenced code block with language`() {
        val blocks = MarkdownParser.parse("```kotlin\nfun main() {}\n```")
        assertThat(blocks).hasSize(1)
        assertThat(blocks[0].type).isEqualTo(MarkdownParser::class.java.let { com.pocketforge.app.ui.components.MdBlock.Type.CODE })
        assertThat(blocks[0].language).isEqualTo("kotlin")
        assertThat(blocks[0].text).contains("fun main")
    }

    @Test
    fun `parses headings`() {
        val blocks = MarkdownParser.parse("# Title\nsome text")
        assertThat(blocks[0].type).isEqualTo(com.pocketforge.app.ui.components.MdBlock.Type.HEADING)
        assertThat(blocks[0].text).isEqualTo("Title")
        assertThat(blocks[1].type).isEqualTo(com.pocketforge.app.ui.components.MdBlock.Type.PARAGRAPH)
    }

    @Test
    fun `parses list items`() {
        val blocks = MarkdownParser.parse("- first\n- second")
        assertThat(blocks).hasSize(2)
        assertThat(blocks[0].type).isEqualTo(com.pocketforge.app.ui.components.MdBlock.Type.LIST_ITEM)
        assertThat(blocks[0].text).isEqualTo("first")
    }

    @Test
    fun `inline formatting produces annotated string`() {
        val codeColor = androidx.compose.ui.graphics.Color(0xFF00E676)
        val linkColor = androidx.compose.ui.graphics.Color(0xFF7C5CFF)
        val s = MarkdownParser.inline("bold **x** and `code`", codeColor, linkColor)
        assertThat(s.length).isGreaterThan(0)
        assertThat(s.toString()).contains("x")
        assertThat(s.toString()).contains("code")
    }
}
