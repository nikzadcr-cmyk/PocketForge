package com.pocketforge.app.core.common

import java.io.File

/**
 * Path helpers shared by workspace, explorer, agent tools and the secret scanner.
 * All workspace file access MUST go through [WorkspaceManager], which uses these
 * helpers to prevent path-traversal outside the project root.
 */
object PathUtils {

    /** Normalizes separators and collapses . / .. segments. */
    fun normalize(path: String): String {
        val parts = mutableListOf<String>()
        for (segment in path.replace('\\', '/').split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty() && parts.last() != "..") parts.removeAt(parts.lastIndex) else parts += ".."
                else -> parts += segment
            }
        }
        return parts.joinToString("/")
    }

    /** True when [child] resolves inside [root] (no escape via ..). */
    fun isInside(root: File, child: File): Boolean {
        val rootPath = normalize(root.absolutePath).trimEnd('/') + "/"
        val childPath = normalize(child.absolutePath)
        return childPath == rootPath.trimEnd('/') || childPath.startsWith(rootPath)
    }

    /** Relative path of [child] against [root]; null when outside. */
    fun relativeTo(root: File, child: File): String? {
        if (!isInside(root, child)) return null
        val rootN = normalize(root.absolutePath)
        val childN = normalize(child.absolutePath)
        return if (childN == rootN) "" else childN.removePrefix("$rootN/")
    }

    fun extension(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    fun sizeText(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024f)
        bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024f * 1024f))
        else -> "%.2f GB".format(bytes / (1024f * 1024f * 1024f))
    }

    /** Binary-ish detection for the editor: skip preview of clearly binary files. */
    fun looksBinary(file: File, sampleBytes: Int = 4096): Boolean {
        if (file.length() == 0L) return false
        val buf = ByteArray(minOf(sampleBytes, file.length().toInt()))
        val read = try { file.inputStream().use { it.read(buf) } } catch (_: Exception) { return true }
        if (read <= 0) return false
        var suspicious = 0
        for (i in 0 until read) {
            val b = buf[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 7 || (b in 14..31)) suspicious++
        }
        return suspicious * 100 / read > 10
    }

    val TEXT_EDITABLE_EXTENSIONS = setOf(
        "kt", "kts", "java", "c", "h", "cpp", "hpp", "cc", "py", "js", "jsx", "ts", "tsx",
        "html", "htm", "css", "scss", "json", "xml", "md", "sql", "sh", "bash", "gradle",
        "properties", "yml", "yaml", "toml", "txt", "csv", "gitignore", "env", "pro", "cmake",
        "ini", "conf", "rb", "go", "rs", "php", "swift", "dart", "log", "lock", "mf", "bat"
    )

    fun isEditable(name: String): Boolean {
        val ext = extension(name)
        if (ext in TEXT_EDITABLE_EXTENSIONS) return true
        return name.equals("makefile", true) || name.equals("dockerfile", true) ||
                name.equals(".gitignore", true) || name.equals(".env", true) || ext.isEmpty() && name.length < 48
    }
}
