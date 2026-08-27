package com.pocketforge.app.core.common

/**
 * Mixed-direction (RTL/LTR) helpers.
 *
 * The app UI follows the active language direction (RTL in Persian) while code,
 * terminal output, file paths, URLs and JSON must always stay LTR. These helpers
 * isolate directional runs so mixed text like:
 *
 *     خطا در فایل /project/src/main.kt
 *
 * does not scramble the embedded path.
 */
object Bidi {

    const val LRE = '\u202A' // Left-to-Right Embedding
    const val RLE = '\u202B' // Right-to-Left Embedding
    const val PDF = '\u202C' // Pop Directional Format
    const val LRM = '\u200E' // Left-to-Right Mark

    /** Wraps [text] in an explicit LTR embedding so paths/code render correctly inside RTL text. */
    fun forceLtr(text: String): String = "$LRE$text$PDF"

    /** Wraps [text] in an explicit RTL embedding. */
    fun forceRtl(text: String): String = "$RLE$text$PDF"

    /**
     * Splits a line into runs of "code-like" (LTR) and natural-language segments.
     * Code-like = contains ASCII path/URL/code markers and no Arabic-script letters.
     * Used by the terminal and log renderers.
     */
    fun codeLikeSegment(text: String): Boolean {
        if (text.isEmpty()) return false
        val hasArabic = text.any { it.code in 0x0600..0x06FF || it.code in 0xFB50..0xFEFF }
        if (hasArabic) return false
        val markers = listOf('/', '\\', ':', '=', '.', '_', '-', '@', '#', '$', '%', '{', '}', '<', '>', ';', '[', ']')
        return text.any { it.code in 0x21..0x7E } && markers.any { it in text }
    }

    /** Appends an invisible LRM after [text] to stop punctuation jumping in RTL paragraphs. */
    fun anchorLtrEnd(text: String): String = "$text$LRM"
}
