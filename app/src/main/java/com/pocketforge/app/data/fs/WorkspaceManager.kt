package com.pocketforge.app.data.fs

import android.content.Context
import com.pocketforge.app.core.common.PathUtils
import com.pocketforge.app.domain.model.FileNode
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.model.ProjectScan
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real filesystem engine inside the app sandbox (spec §16, §11).
 * Every project lives under filesDir/workspace/<projectId>-<name>.
 * All operations are path-sandboxed; traversal outside the project root is rejected.
 */
@Singleton
class WorkspaceManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) {
    val root: File get() = File(context.filesDir, "workspace").apply { mkdirs() }

    fun projectDir(project: Project): File = File(project.path)

    fun newProjectDirectory(name: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9._\\-\\u0600-\\u06FF ]"), "_").ifBlank { "project" }
        var dir = File(root, safe)
        var i = 1
        while (dir.exists()) dir = File(root, "${safe}-${i++}")
        dir.mkdirs()
        return dir
    }

    private fun resolveSandboxed(project: Project, relativePath: String): File {
        val base = projectDir(project)
        val resolved = File(base, PathUtils.normalize(relativePath))
        if (!PathUtils.isInside(base.canonicalFile, resolved)) {
            throw SecurityException("Path escapes workspace: $relativePath")
        }
        return resolved
    }

    fun listTree(project: Project, maxEntries: Int = 4000): FileNode {
        val base = projectDir(project)
        var count = 0
        fun build(dir: File, depth: Int): FileNode {
            val children = mutableListOf<FileNode>()
            if (depth < 12) {
                val files = dir.listFiles()?.sortedWith(
                    compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
                ) ?: emptyList()
                for (f in files) {
                    if (count++ >= maxEntries) break
                    children += if (f.isDirectory) build(f, depth + 1)
                    else FileNode(f.name, rel(base, f), false, f.length())
                }
            }
            return FileNode(dir.name, rel(base, dir), true, 0, children)
        }
        return build(base, 0)
    }

    private fun rel(base: File, f: File): String =
        PathUtils.relativeTo(base, f) ?: f.name

    suspend fun createFile(project: Project, relativePath: String, content: String): File = withContext(io) {
        val f = resolveSandboxed(project, relativePath)
        f.parentFile?.mkdirs()
        if (!f.exists()) f.createNewFile()
        if (content.isNotEmpty()) f.writeText(content)
        f
    }
        .also { WorkspaceBus.bump() }

    suspend fun createDirectory(project: Project, relativePath: String): File = withContext(io) {
        resolveSandboxed(project, relativePath).apply { mkdirs() }
    }
        .also { WorkspaceBus.bump() }

    suspend fun rename(project: Project, relativePath: String, newName: String): File = withContext(io) {
        val src = resolveSandboxed(project, relativePath)
        require(newName.isNotBlank() && !newName.contains('/')) { "Invalid name" }
        val dst = File(src.parentFile, newName)
        if (!PathUtils.isInside(projectDir(project).canonicalFile, dst.canonicalFile)) {
            throw SecurityException("Rename escapes workspace")
        }
        if (!src.renameTo(dst)) throw IOException("Rename failed: $relativePath -> $newName")
        dst
    }
        .also { WorkspaceBus.bump() }

    suspend fun delete(project: Project, relativePaths: List<String>): Int = withContext(io) {
        var n = 0
        for (p in relativePaths) {
            val f = resolveSandboxed(project, p)
            if (f.deleteRecursively()) n++
        }
        n
    }
        .also { WorkspaceBus.bump() }

    suspend fun copy(project: Project, from: String, toDir: String): File = withContext(io) {
        val src = resolveSandboxed(project, from)
        val dstDir = resolveSandboxed(project, toDir).apply { mkdirs() }
        val dst = uniqueChild(dstDir, src.name)
        if (src.isDirectory) src.copyRecursively(dst, overwrite = false)
        else src.copyTo(dst, overwrite = false)
        dst
    }
        .also { WorkspaceBus.bump() }

    suspend fun move(project: Project, from: String, toDir: String): File = withContext(io) {
        val src = resolveSandboxed(project, from)
        val dstDir = resolveSandboxed(project, toDir).apply { mkdirs() }
        val dst = uniqueChild(dstDir, src.name)
        if (!src.renameTo(dst)) throw IOException("Move failed: $from")
        dst
    }
        .also { WorkspaceBus.bump() }

    suspend fun duplicate(project: Project, relativePath: String): File = withContext(io) {
        val src = resolveSandboxed(project, relativePath)
        val dstDir = src.parentFile ?: projectDir(project)
        val base = src.name.substringBeforeLast(".", src.name)
        val ext = src.name.substringAfterLast(".", "")
        val dstName = if (ext.isNotEmpty() && src.isFile) "$base copy.$ext" else "${src.name} copy"
        val dst = uniqueChild(dstDir, dstName)
        if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst)
        dst
    }
        .also { WorkspaceBus.bump() }

    private fun uniqueChild(dir: File, name: String): File {
        var dst = File(dir, name)
        var i = 1
        while (dst.exists()) {
            val base = name.substringBeforeLast(".")
            val ext = name.substringAfterLast(".", "")
            dst = if (ext.isNotEmpty() && name.contains('.')) File(dir, "$base-$i.$ext") else File(dir, "$name-$i")
            i++
        }
        return dst
    }

    suspend fun readText(project: Project, relativePath: String): String = withContext(io) {
        resolveSandboxed(project, relativePath).readText()
    }

    suspend fun writeText(project: Project, relativePath: String, content: String) = withContext(io) {
        val f = resolveSandboxed(project, relativePath)
        f.parentFile?.mkdirs()
        f.writeText(content)
    }
        .also { WorkspaceBus.bump() }

    fun fileFor(project: Project, relativePath: String): File = resolveSandboxed(project, relativePath)

    // ---------- ZIP (spec §32) ----------

    /** Creates a ZIP at [destination] containing the given project-relative entries. */
    suspend fun zip(project: Project, entries: List<String>, destination: File): Long = withContext(io) {
        val base = projectDir(project)
        ZipOutputStream(destination.outputStream().buffered()).use { zip ->
            val seen = HashSet<String>()
            for (entry in entries) {
                val f = resolveSandboxed(project, entry)
                if (f.isFile) {
                    addFileEntry(zip, base, f, seen)
                } else {
                    f.walkTopDown().filter { it.isFile }.forEach { addFileEntry(zip, base, it, seen) }
                }
            }
        }
        destination.length()
    }
        .also { WorkspaceBus.bump() }

    private fun addFileEntry(zip: ZipOutputStream, base: File, file: File, seen: MutableSet<String>) {
        val rel = rel(base, file)
        if (!seen.add(rel)) return
        val entry = ZipEntry(rel)
        entry.time = file.lastModified()
        zip.putNextEntry(entry)
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    /**
     * Extracts a ZIP into the project directory. Protects against Zip-Slip path
     * traversal (spec §32): entries resolving outside [intoDir] are rejected.
     */
    suspend fun unzip(project: Project, zipFile: File, intoDir: String): Int = withContext(io) {
        val target = resolveSandboxed(project, intoDir).apply { mkdirs() }
        var count = 0
        ZipFile(zipFile).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val outFile = File(target, entry.name)
                if (!PathUtils.isInside(target.canonicalFile, outFile.canonicalFile)) {
                    throw SecurityException("Blocked zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    zf.getInputStream(entry).use { input -> outFile.outputStream().use { input.copyTo(it) } }
                    count++
                }
            }
        }
        count
    }
        .also { WorkspaceBus.bump() }

    /** Extracts a ZIP coming from the SAF picker into a brand-new project directory. */
    suspend fun unzipToNewProjectDir(zipFile: File, projectName: String): Pair<File, Int> = withContext(io) {
        val dir = newProjectDirectory(projectName)
        var count = 0
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(dir, entry.name)
                if (!PathUtils.isInside(dir.canonicalFile, outFile.canonicalFile)) {
                    throw SecurityException("Blocked zip entry: ${entry.name}")
                }
                if (entry.isDirectory) outFile.mkdirs()
                else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { zis.copyTo(it) }
                    count++
                }
                entry = zis.nextEntry
            }
        }
        dir to count
    }
        .also { WorkspaceBus.bump() }

    /** Project scanner (spec §44–45): build system, language, framework, entry points. */
    fun analyze(project: Project): ProjectScan {
        val base = projectDir(project)
        val names = base.walkTopDown()
            .onEnter { it.name != ".git" && it.name != "build" && it.name != "node_modules" }
            .filter { it.isFile }
            .map { it.name }
            .take(3000)
            .toList()
        val manifest = ProjectScan.MANIFESTS.firstOrNull { it in names }
        val (lang, framework) = when {
            "package.json" in names -> "JavaScript/TypeScript" to detectJsFramework(base)
            "build.gradle.kts" in names || "build.gradle" in names || "settings.gradle" in names -> "Kotlin/Java" to detectGradleFramework(base)
            "pom.xml" in names -> "Java" to "Maven"
            "requirements.txt" in names || "pyproject.toml" in names -> "Python" to null
            "Cargo.toml" in names -> "Rust" to "Cargo"
            "go.mod" in names -> "Go" to null
            "CMakeLists.txt" in names -> "C/C++" to "CMake"
            "Makefile" in names -> "C/C++" to "Make"
            else -> dominantLanguage(names) to null
        }
        val entries = listOfNotNull(
            listOf("main.py", "index.js", "index.ts", "app.py", "Main.kt", "main.c", "main.cpp", "src/main.rs", "main.go")
                .firstOrNull { it in names },
            names.firstOrNull { it.endsWith(".kt") && it.contains("Application") },
        )
        return ProjectScan(manifest, lang, framework, entries, manifest)
    }

    private fun detectJsFramework(base: File): String? = try {
        val text = File(base, "package.json").readText()
        listOf("react", "vue", "svelte", "next", "angular", "express").firstOrNull { "\"$it" in text || it in text }
    } catch (_: Exception) { null }

    private fun detectGradleFramework(base: File): String? = try {
        val files = base.walkTopDown().filter { it.name.endsWith(".gradle") || it.name.endsWith(".gradle.kts") }
            .take(10).map { it.readText() }.toList().joinToString("\n")
        when {
            "com.android.application" in files -> "Android"
            "kotlin(\"jvm\")" in files || "kotlin-jvm" in files -> "Kotlin/JVM"
            "spring" in files -> "Spring"
            else -> null
        }
    } catch (_: Exception) { null }

    private fun dominantLanguage(names: List<String>): String {
        val counts = mutableMapOf<String, Int>()
        for (n in names) {
            val ext = PathUtils.extension(n)
            if (ext.isNotBlank()) counts[ext] = (counts[ext] ?: 0) + 1
        }
        val top = counts.maxByOrNull { it.value }?.key
        return when (top) {
            "kt", "kts" -> "Kotlin"
            "java" -> "Java"
            "c", "h" -> "C"
            "cpp", "hpp", "cc" -> "C++"
            "py" -> "Python"
            "js", "jsx" -> "JavaScript"
            "ts", "tsx" -> "TypeScript"
            "html" -> "HTML"
            "css" -> "CSS"
            "md" -> "Markdown"
            "sql" -> "SQL"
            "sh" -> "Shell"
            else -> top?.uppercase() ?: "Mixed"
        }
    }

    /** Statistics shown on Home / project cards. */
    fun stats(project: Project): Pair<Int, Long> {
        val base = projectDir(project)
        var files = 0
        var bytes = 0L
        base.walkTopDown().onEnter { it.name != ".git" }.forEach {
            if (it.isFile) { files++; bytes += it.length() }
        }
        return files to bytes
    }
}
