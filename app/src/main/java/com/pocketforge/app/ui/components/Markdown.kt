package com.pocketforge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors

/**
 * Lightweight Markdown renderer for chat messages (spec §18):
 * headings, bold/italic/inline-code, fenced code blocks, lists, blockquotes, links.
 * No heavy external dependency; sufficient for LLM output.
 */
data class MdBlock(
    val type: Type,
    val text: String,
    val language: String? = null,
) {
    enum class Type { PARAGRAPH, HEADING, CODE, LIST_ITEM, NUMBERED_ITEM, QUOTE, HR }
}

object MarkdownParser {
    fun parse(md: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val lines = md.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.trimStart().startsWith("```") -> {
                    val lang = line.trimStart().removePrefix("```").trim().ifBlank { null }
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                        code.appendLine(lines[i])
                        i++
                    }
                    i++ // closing fence
                    blocks += MdBlock(MdBlock.Type.CODE, code.toString().trimEnd('\n'), lang)
                }
                line.startsWith("#") -> {
                    blocks += MdBlock(MdBlock.Type.HEADING, line.trimStart('#').trim())
                    i++
                }
                line.trim() == "---" || line.trim() == "***" -> {
                    blocks += MdBlock(MdBlock.Type.HR, "")
                    i++
                }
                line.startsWith("> ") || line == ">" -> {
                    val quote = StringBuilder(line.removePrefix("> ").trim())
                    i++
                    while (i < lines.size && (lines[i].startsWith("> ") || lines[i] == ">")) {
                        quote.appendLine(lines[i].removePrefix("> "))
                        i++
                    }
                    blocks += MdBlock(MdBlock.Type.QUOTE, quote.toString())
                }
                line.trimStart().matches(Regex("""[-*+]\s+.+""")) -> {
                    blocks += MdBlock(MdBlock.Type.LIST_ITEM, line.trimStart().substringAfter(' ').trim())
                    i++
                }
                line.trimStart().matches(Regex("""\d+[.)]\s+.+""")) -> {
                    val num = line.trimStart().substringBefore('.')
                    val body = line.trimStart().substringAfter(' ').trim()
                    blocks += MdBlock(MdBlock.Type.NUMBERED_ITEM, "$num\u200E. $body")
                    i++
                }
                line.isBlank() -> i++
                else -> {
                    val para = StringBuilder(line)
                    i++
                    while (i < lines.size && lines[i].isNotBlank() &&
                        !lines[i].trimStart().startsWith("```") && !lines[i].startsWith("#") &&
                        !lines[i].startsWith("> ") && !lines[i].trimStart().matches(Regex("""[-*+]\s+.+"""))
                    ) {
                        para.append(' ').append(lines[i].trim())
                        i++
                    }
                    blocks += MdBlock(MdBlock.Type.PARAGRAPH, para.toString())
                }
            }
        }
        return blocks
    }

    /** Inline formatting: **bold**, *italic*, `code`, [text](url). */
    fun inline(md: String, codeColor: androidx.compose.ui.graphics.Color, linkColor: androidx.compose.ui.graphics.Color): AnnotatedString =
        buildAnnotatedString {
            var rest = md
            while (rest.isNotEmpty()) {
                val codeStart = rest.indexOf('`')
                val boldStart = rest.indexOf("**")
                val linkMatch = Regex("""\[([^\]]+)\]\(([^)]+)\)""").find(rest)
                val candidates = listOfNotNull(
                    if (codeStart >= 0) codeStart else null,
                    if (boldStart >= 0) boldStart else null,
                    linkMatch?.range?.first,
                )
                if (candidates.isEmpty()) {
                    appendItalicAware(rest)
                    break
                }
                val next = candidates.min()
                if (next > 0) {
                    appendItalicAware(rest.substring(0, next))
                    rest = rest.substring(next)
                }
                when {
                    rest.startsWith("`") -> {
                        val end = rest.indexOf('`', 1)
                        if (end > 0) {
                            withStyle(SpanStyle(fontFamily = JetBrainsMono, background = codeColor.copy(alpha = 0.15f), color = codeColor)) {
                                append(rest.substring(1, end))
                            }
                            rest = rest.substring(end + 1)
                        } else {
                            append(rest); break
                        }
                    }
                    rest.startsWith("**") -> {
                        val end = rest.indexOf("**", 2)
                        if (end > 0) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(rest.substring(2, end)) }
                            rest = rest.substring(end + 2)
                        } else {
                            append(rest); break
                        }
                    }
                    linkMatch != null && rest.startsWith(linkMatch.value) -> {
                        pushStringAnnotation("URL", linkMatch.groupValues[2])
                        withStyle(SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) {
                            append(linkMatch.groupValues[1])
                        }
                        pop()
                        rest = rest.substring(linkMatch.value.length)
                    }
                    else -> {
                        append(rest.take(1))
                        rest = rest.substring(1)
                    }
                }
            }
        }

    /** Handles *italic* fallback within plain runs. */
    private fun AnnotatedString.Builder.appendItalicAware(text: String) {
        val parts = text.split(Regex("""(?<!\*)\*(?!\*)"""))
        parts.forEachIndexed { idx, part ->
            if (idx % 2 == 1) withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(part) }
            else append(part)
        }
    }
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    onCodeBlockAction: ((code: String, language: String?) -> Unit)? = null,
) {
    val dark = isSystemInDarkTheme()
    val codeColor = if (dark) PfColors.TerminalGreen else androidx.compose.ui.graphics.Color(0xFF2E7D32)
    val linkColor = MaterialTheme.colorScheme.primary
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (block in blocks) {
            when (block.type) {
                MdBlock.Type.HEADING -> Text(
                    MarkdownParser.inline(block.text, codeColor, linkColor),
                    style = MaterialTheme.typography.titleMedium,
                )
                MdBlock.Type.CODE -> Column(
                    Modifier
                        .fillMaxWidth()
                        .background(PfColors.TerminalBackground, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            block.language ?: "code",
                            style = MaterialTheme.typography.labelSmall,
                            color = PfColors.TerminalGray,
                            modifier = Modifier.weight(1f),
                        )
                        if (onCodeBlockAction != null) {
                            IconButton(onClick = { onCodeBlockAction(block.text, block.language) }) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = "copy",
                                    tint = PfColors.TerminalGray,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Text(
                        remember(block.text) {
                            buildAnnotatedString { append(block.text) }
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMono,
                            color = PfColors.TerminalWhite,
                        ),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }
                MdBlock.Type.LIST_ITEM -> Row {
                    Text("•  ", color = MaterialTheme.colorScheme.primary)
                    Text(
                        MarkdownParser.inline(block.text, codeColor, linkColor),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                MdBlock.Type.NUMBERED_ITEM -> Text(
                    MarkdownParser.inline(block.text, codeColor, linkColor),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 4.dp),
                )
                MdBlock.Type.QUOTE -> Row {
                    Text(
                        MarkdownParser.inline(block.text, codeColor, linkColor),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                    )
                }
                MdBlock.Type.HR -> androidx.compose.foundation.layout.Spacer(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp)
                        .background(MaterialTheme.colorScheme.outline),
                )
                MdBlock.Type.PARAGRAPH -> Text(
                    MarkdownParser.inline(block.text, codeColor, linkColor),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
