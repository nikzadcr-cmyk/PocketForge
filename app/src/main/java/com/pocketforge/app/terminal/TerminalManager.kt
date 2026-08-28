package com.pocketforge.app.terminal

import com.pocketforge.app.data.fs.WorkspaceBus
import com.pocketforge.app.domain.model.TerminalLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Multi-session / multi-tab terminal manager (spec §14, v1.2.0 overhaul).
 * All UI surfaces (Terminal screen, Agent run_command, build system) share this engine.
 *
 * Reliability: if the persistent shell cannot spawn on a given device (OEM
 * restriction), the manager transparently switches that tab to per-command
 * execution (sh -c) so commands ALWAYS produce output.
 *
 * v1.2.0 additions:
 *  - per-session command history (shared, survives tab switches)
 *  - Ctrl+C (real /proc child-kill) and Ctrl+D routing
 *  - friendly "command unavailable" detection (raw line preserved for Developer Mode)
 *  - WorkspaceBus bumps so File Manager/Search instantly see terminal mutations
 */
@Singleton
class TerminalManager @Inject constructor(
    private val runner: CommandRunner,
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) {
    data class Tab(
        val id: String,
        val title: String,
        val cwd: String,
        val lines: List<TerminalLine> = emptyList(),
        val alive: Boolean = false,
        val perCommandMode: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + io)
    private val sessions = ConcurrentHashMap<String, ShellSession>()
    private val buffers = ConcurrentHashMap<String, MutableList<TerminalLine>>()
    private val cwds = ConcurrentHashMap<String, String>()
    private val startDirs = ConcurrentHashMap<String, File>()
    private val titles = ConcurrentHashMap<String, String>()
    private val ready = ConcurrentHashMap<String, Boolean>()
    private val perCommandMode = ConcurrentHashMap<String, Boolean>()

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    val tabs: StateFlow<List<Tab>> = _tabs

    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history

    private val MAX_LINES = 3000
    private val MAX_HISTORY = 200

    fun createSession(startDir: File, title: String = shellTitle(startDir)): String {
        val id = "term-${System.currentTimeMillis()}"
        buffers[id] = mutableListOf()
        cwds[id] = startDir.absolutePath
        startDirs[id] = startDir
        titles[id] = title
        // absence of ready[id] means "not reported yet"
        perCommandMode[id] = false
        val session = ShellSession.start(
            workingDir = startDir,
            scope = scope,
            io = io,
            sink = { line ->
                appendLine(id, line)
                // A failed spawn automatically flips the tab to per-command mode.
                if (line.stream == TerminalLine.Stream.SYSTEM && line.text.startsWith("shell failed:")) {
                    perCommandMode[id] = true
                    appendLine(id, TerminalLine("— per-command mode enabled (commands still run) —", TerminalLine.Stream.SYSTEM))
                }
            },
            onExit = { refreshTab(id) },
            onReady = { ok -> ready[id] = ok },
        )
        sessions[id] = session
        refreshTab(id)
        return id
    }

    fun write(sessionId: String, command: String) {
        scope.launch(io) {
            // Echo the command exactly once, from the manager (single source of truth).
            appendLine(sessionId, TerminalLine(command, TerminalLine.Stream.STDIN))
            // Wait until the shell reports readiness (max 3s) before routing.
            var waited = 0
            while (ready[sessionId] == null && waited < 3000 && perCommandMode[sessionId] != true) {
                kotlinx.coroutines.delay(50)
                waited += 50
            }
            if (perCommandMode[sessionId] == true || ready[sessionId] == false ||
                sessions[sessionId]?.isAlive() != true
            ) {
                runPerCommand(sessionId, command)
            } else {
                sessions[sessionId]?.write(command)
            }
            kotlinx.coroutines.delay(250)
            detectCwd(sessionId, command)
            rememberCommand(command)
            WorkspaceBus.bump()
        }
    }

    /** Ctrl+C: interrupt running children (persistent mode) or kill one-shot process. */
    fun interrupt(sessionId: String) {
        val s = sessions[sessionId]
        if (s != null && s.isAlive() && perCommandMode[sessionId] != true) {
            s.sendInterrupt()
        } else {
            runner.killActive()
            appendLine(sessionId, TerminalLine("^C", TerminalLine.Stream.SYSTEM))
        }
    }

    /** Ctrl+D: end the interactive shell. */
    fun sendEof(sessionId: String) {
        sessions[sessionId]?.sendEof()
    }

    fun clear(sessionId: String) {
        buffers[sessionId]?.let { buf ->
            synchronized(buf) { buf.clear() }
            appendLine(sessionId, TerminalLine("— cleared —", TerminalLine.Stream.SYSTEM))
        }
    }

    private fun rememberCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        val current = _history.value
        if (current.lastOrNull() == trimmed) return
        _history.value = (current + trimmed).takeLast(MAX_HISTORY)
    }

    /** Fallback execution path: one sh -c process per command. */
    private suspend fun runPerCommand(sessionId: String, command: String) {
        val cwd = File(cwds[sessionId] ?: startDirs[sessionId]?.absolutePath ?: "/")
        val result = runner.run(cwd, command, timeoutMs = 60_000)
        result.stdout.lines().filter { it.isNotBlank() }.forEach {
            appendLine(sessionId, TerminalLine(it, TerminalLine.Stream.STDOUT))
        }
        result.stderr.lines().filter { it.isNotBlank() }.forEach {
            appendLine(sessionId, TerminalLine(it, TerminalLine.Stream.STDERR))
        }
        if (result.exitCode != 0) {
            appendLine(sessionId, TerminalLine("— exit ${result.exitCode} —", TerminalLine.Stream.SYSTEM))
        }
    }

    private fun detectCwd(sessionId: String, command: String) {
        val trimmed = command.trim()
        if (trimmed.startsWith("cd ")) {
            val target = trimmed.removePrefix("cd").trim().trim('"', '\'')
            val base = cwds[sessionId] ?: "/"
            val resolved = File(base).resolve(if (target == "~") "." else target)
            val path = runCatching { resolved.canonicalPath }.getOrDefault(base)
            cwds[sessionId] = path
            titles[sessionId] = shellTitleFromPath(path)
            refreshTab(sessionId)
        }
    }

    fun cwdOf(sessionId: String): String = cwds[sessionId] ?: "/"

    fun killSession(sessionId: String) {
        sessions[sessionId]?.kill()
        sessions.remove(sessionId)
        buffers.remove(sessionId)
        cwds.remove(sessionId)
        startDirs.remove(sessionId)
        titles.remove(sessionId)
        ready.remove(sessionId)
        perCommandMode.remove(sessionId)
        refreshTabs()
    }

    fun killAll() {
        sessions.keys.toList().forEach { killSession(it) }
    }

    fun aliveCount(): Int = sessions.values.count { it.isAlive() }

    fun hasAny(): Boolean = sessions.isNotEmpty()

    fun appendLine(id: String, line: TerminalLine) {
        buffers[id]?.let { buf ->
            synchronized(buf) {
                buf.add(line)
                while (buf.size > MAX_LINES) buf.removeAt(0)
            }
            refreshTab(id)
        }
    }

    private fun refreshTab(id: String) {
        refreshTabs()
    }

    private fun refreshTabs() {
        val list = mutableListOf<Tab>()
        for ((id, buf) in buffers) {
            list += Tab(
                id = id,
                title = titles[id] ?: shellTitleFromPath(cwds[id] ?: "/"),
                cwd = cwds[id] ?: "/",
                lines = synchronized(buf) { buf.toList() },
                alive = sessions[id]?.isAlive() == true,
                perCommandMode = perCommandMode[id] == true,
            )
        }
        _tabs.value = list.sortedBy { it.id }
    }

    companion object {
        fun shellTitle(dir: File): String = shellTitleFromPath(dir.absolutePath)

        fun shellTitleFromPath(path: String): String =
            path.trimEnd('/').substringAfterLast('/').ifBlank { "/" }.take(16)
    }
}
