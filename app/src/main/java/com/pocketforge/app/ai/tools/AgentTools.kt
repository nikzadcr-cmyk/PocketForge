package com.pocketforge.app.ai.tools

import com.pocketforge.app.core.common.PathUtils
import com.pocketforge.app.data.fs.WorkspaceManager
import com.pocketforge.app.data.git.GitManager
import com.pocketforge.app.data.search.WebSearchEngine
import com.pocketforge.app.domain.model.AgentPermission
import com.pocketforge.app.domain.model.AgentToolDef
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.model.ToolResult
import com.pocketforge.app.terminal.CommandRunner
import java.io.File

/**
 * Registry of executable tools exposed to the Agent (spec §23).
 * Every tool declares its required permission; the orchestrator consults the
 * PermissionManager BEFORE executing.
 */
class AgentTools(
    private val project: Project,
    private val workspace: WorkspaceManager,
    private val git: GitManager,
    private val commandRunner: CommandRunner,
    private val search: WebSearchEngine,
) {
    val projectDir: File get() = workspace.projectDir(project)

    private fun res(block: () -> String): ToolResult = try {
        ToolResult.Ok(block())
    } catch (e: Exception) {
        ToolResult.Err(e.message ?: e.javaClass.simpleName)
    }

    private fun file(relativePath: String): File {
        val f = File(projectDir, PathUtils.normalize(relativePath))
        if (!PathUtils.isInside(projectDir.canonicalFile, f.canonicalFile)) {
            throw SecurityException("path escapes project: $relativePath")
        }
        return f
    }

    private val tools: Map<String, Pair<AgentToolDef, (Map<String, String>) -> ToolResult>> = buildMap {
        fun register(
            name: String, description: String, permission: AgentPermission,
            schema: String, handler: (Map<String, String>) -> ToolResult,
        ) {
            put(name, AgentToolDef(name, description, permission, schema) to handler)
        }

        register("read_file", "Read a text file in the project. Args: path", AgentPermission.READ,
            """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""") { a ->
            res {
                val f = file(a["path"] ?: error("path required"))
                require(f.exists()) { "not found: ${a["path"]}" }
                if (f.length() > 400_000) "File too large (${f.length()} bytes). First 400KB:\n" + f.readText().take(400_000)
                else f.readText()
            }
        }

        register("write_file", "Create or overwrite a text file. Args: path, content", AgentPermission.WRITE,
            """{"type":"object","properties":{"path":{"type":"string"},"content":{"type":"string"}},"required":["path","content"]}""") { a ->
            res {
                val f = file(a["path"] ?: error("path required"))
                f.parentFile?.mkdirs()
                f.writeText(a["content"] ?: "")
                "Wrote ${a["path"]} (${(a["content"] ?: "").length} chars)"
            }
        }

        register("edit_file", "Replace exact old text with new text in a file. Args: path, old_text, new_text", AgentPermission.WRITE,
            """{"type":"object","properties":{"path":{"type":"string"},"old_text":{"type":"string"},"new_text":{"type":"string"}},"required":["path","old_text","new_text"]}""") { a ->
            res {
                val f = file(a["path"] ?: error("path required"))
                require(f.exists()) { "not found: ${a["path"]}" }
                val original = f.readText()
                val old = a["old_text"] ?: error("old_text required")
                val new = a["new_text"] ?: ""
                require(original.contains(old)) { "old_text not found in ${a["path"]}" }
                val updated = original.replaceFirst(old, new)
                f.writeText(updated)
                "Edited ${a["path"]}: ${old.length} chars -> ${new.length} chars"
            }
        }

        register("delete_file", "Delete a file or directory. Args: path", AgentPermission.DELETE,
            """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""") { a ->
            res {
                val f = file(a["path"] ?: error("path required"))
                val n = if (f.isDirectory) f.walkTopDown().count() else 1
                require(f.deleteRecursively()) { "delete failed" }
                "Deleted ${a["path"]} ($n items)"
            }
        }

        register("create_directory", "Create a directory. Args: path", AgentPermission.WRITE,
            """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""") { a ->
            res { file(a["path"] ?: error("path required")).mkdirs().let { "Directory ready: ${a["path"]}" } }
        }

        register("list_files", "List project files recursively (name + size). No args.", AgentPermission.READ,
            """{"type":"object","properties":{},"required":[]}""") { _ ->
            res {
                projectDir.walkTopDown()
                    .onEnter { it.name != ".git" && it.name != "build" && it.name != "node_modules" }
                    .take(300)
                    .joinToString("\n") { f ->
                        (if (f.isDirectory) "[dir] " else "") + (PathUtils.relativeTo(projectDir, f) ?: f.name) +
                                if (f.isFile) " (${f.length()}b)" else ""
                    }
                    .ifBlank { "(empty project)" }
            }
        }

        register("search_files", "Search file contents. Args: query, regex(optional true/false)", AgentPermission.READ,
            """{"type":"object","properties":{"query":{"type":"string"},"regex":{"type":"string"}},"required":["query"]}""") { a ->
            res {
                val hits = FileSearchHelper.search(projectDir, a["query"] ?: "", a["regex"] == "true")
                if (hits.isEmpty()) "No matches" else hits.take(40).joinToString("\n") { "${it.file}:${it.line}: ${it.lineText.trim().take(160)}" }
            }
        }

        register("move_file", "Move/rename a file. Args: from, to_dir", AgentPermission.WRITE,
            """{"type":"object","properties":{"from":{"type":"string"},"to_dir":{"type":"string"}},"required":["from","to_dir"]}""") { a ->
            res {
                val dst = kotlinx.coroutines.runBlocking {
                    workspace.move(project, a["from"] ?: error("from required"), a["to_dir"] ?: ".")
                }
                "Moved to ${dst.name}"
            }
        }

        register("copy_file", "Copy a file. Args: from, to_dir", AgentPermission.WRITE,
            """{"type":"object","properties":{"from":{"type":"string"},"to_dir":{"type":"string"}},"required":["from","to_dir"]}""") { a ->
            res {
                val dst = kotlinx.coroutines.runBlocking {
                    workspace.copy(project, a["from"] ?: error("from required"), a["to_dir"] ?: ".")
                }
                "Copied to ${dst.name}"
            }
        }

        register("run_command", "Execute a shell command in the project directory. Args: command, timeout_ms(optional)", AgentPermission.EXECUTE,
            """{"type":"object","properties":{"command":{"type":"string"},"timeout_ms":{"type":"string"}},"required":["command"]}""") { a ->
            res {
                val cmd = a["command"] ?: error("command required")
                val timeout = a["timeout_ms"]?.toLongOrNull() ?: 20_000L
                val r = kotlinx.coroutines.runBlocking {
                    commandRunner.run(projectDir, cmd, timeout.coerceAtMost(60_000))
                }
                buildString {
                    append("exit=$")
                    append(r.exitCode)
                    if (r.stdout.isNotBlank()) append("\n--stdout--\n").append(r.stdout.take(8000))
                    if (r.stderr.isNotBlank()) append("\n--stderr--\n").append(r.stderr.take(4000))
                }
            }
        }

        register("git_status", "Git status. No args.", AgentPermission.GIT,
            """{"type":"object","properties":{},"required":[]}""") { _ ->
            res {
                val r = kotlinx.coroutines.runBlocking { git.status(project) }
                when (r) {
                    is com.pocketforge.app.core.common.AppResult.Success ->
                        r.data.joinToString("\n") { "${it.state.name.take(1)} ${it.path}" }.ifBlank { "Clean working tree" }
                    is com.pocketforge.app.core.common.AppResult.Failure ->
                        "git status failed: ${r.error.kind.name}"
                }
            }
        }

        register("git_diff", "Git diff (working tree). No args.", AgentPermission.GIT,
            """{"type":"object","properties":{},"required":[]}""") { _ ->
            res {
                val r = kotlinx.coroutines.runBlocking { git.diff(project) }
                (r as? com.pocketforge.app.core.common.AppResult.Success)
                    ?.data?.files?.joinToString("\n\n") { "=== ${it.path} (${it.changeType}) ===\n${it.patch.take(2000)}" }
                    ?.takeIf { it.isNotBlank() } ?: "No changes"
            }
        }

        register("git_commit", "Stage all + commit. Args: message", AgentPermission.GIT,
            """{"type":"object","properties":{"message":{"type":"string"}},"required":["message"]}""") { a ->
            res {
                kotlinx.coroutines.runBlocking { git.stageAll(project) }
                val r = kotlinx.coroutines.runBlocking {
                    git.commit(project, a["message"] ?: "Agent update", "PocketForge Agent", "agent@pocketforge.local")
                }
                (r as? com.pocketforge.app.core.common.AppResult.Success)?.data ?: "commit failed"
            }
        }

        register("git_clone", "Clone an https repo into the project tree is NOT allowed inside a project; reports guidance.", AgentPermission.GIT,
            """{"type":"object","properties":{"url":{"type":"string"}},"required":["url"]}""") { _ ->
            ToolResult.Err("Use Home > Clone Repository instead — clones create new projects.")
        }

        register("zip_project", "Create a ZIP of given paths. Args: paths(comma separated), dest", AgentPermission.WRITE,
            """{"type":"object","properties":{"paths":{"type":"string"},"dest":{"type":"string"}},"required":["paths","dest"]}""") { a ->
            res {
                val entries = (a["paths"] ?: ".").split(',').map { it.trim() }
                val dest = file(a["dest"] ?: error("dest required"))
                val size = kotlinx.coroutines.runBlocking { workspace.zip(project, entries, dest) }
                "ZIP created: ${dest.name} ($size bytes)"
            }
        }

        register("unzip", "Extract a ZIP into a directory. Args: zip_path, into", AgentPermission.WRITE,
            """{"type":"object","properties":{"zip_path":{"type":"string"},"into":{"type":"string"}},"required":["zip_path","into"]}""") { a ->
            res {
                val n = kotlinx.coroutines.runBlocking {
                    workspace.unzip(project, file(a["zip_path"] ?: error("zip required")), a["into"] ?: ".")
                }
                "Extracted $n files"
            }
        }

        register("web_search", "Search the web. Args: query", AgentPermission.NETWORK,
            """{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}""") { a ->
            res {
                val r = kotlinx.coroutines.runBlocking { search.search(a["query"] ?: error("query required"), 6) }
                when (r) {
                    is com.pocketforge.app.core.common.AppResult.Success ->
                        r.data.joinToString("\n") { "[${it.title}](${it.url})\n${it.snippet.take(200)}" }.ifBlank { "No results" }
                    is com.pocketforge.app.core.common.AppResult.Failure ->
                        "Search failed: ${r.error.kind.name} ${r.error.debugMessage.orEmpty()}"
                }
            }
        }

        register("analyze_project", "Detect language/framework/build-system/entry-points. No args.", AgentPermission.READ,
            """{"type":"object","properties":{},"required":[]}""") { _ ->
            res {
                val scan = workspace.analyze(project)
                "language=${scan.language} framework=${scan.frameworkHint ?: "?"} buildSystem=${scan.buildSystem ?: "?"} entries=${scan.entryPoints}"
            }
        }
    }

    fun defs(): List<AgentToolDef> = tools.values.map { it.first }

    fun get(name: String): ((Map<String, String>) -> ToolResult)? = tools[name]?.second

    fun permissionOf(name: String): AgentPermission? = tools[name]?.first?.permission
}

object FileSearchHelper {
    fun search(root: File, query: String, regex: Boolean): List<com.pocketforge.app.domain.model.SearchHit> {
        if (query.isBlank()) return emptyList()
        val pattern = try {
            val body = if (regex) query else Regex.escape(query)
            Regex(body, RegexOption.IGNORE_CASE)
        } catch (_: Exception) {
            return emptyList()
        }
        val hits = mutableListOf<com.pocketforge.app.domain.model.SearchHit>()
        root.walkTopDown()
            .onEnter { it.name != ".git" && it.name != "build" }
            .filter { it.isFile && it.length() < 1 shl 20 && PathUtils.isEditable(it.name) }
            .forEach { f ->
                runCatching {
                    f.useLines { lines ->
                        lines.forEachIndexed { i, line ->
                            if (pattern.containsMatchIn(line)) {
                                hits += com.pocketforge.app.domain.model.SearchHit(
                                    PathUtils.relativeTo(root, f) ?: f.name, i + 1, 1, line.take(300)
                                )
                            }
                        }
                    }
                }
            }
        return hits
    }
}
