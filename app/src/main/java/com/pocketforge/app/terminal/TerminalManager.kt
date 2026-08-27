package com.pocketforge.app.terminal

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
 * Multi-session / multi-tab terminal manager (spec §14).
 * All UI surfaces (Terminal screen, Agent run_command, build system) share this engine.
 *
 * Reliability (v1.1.0): if the persistent shell cannot spawn on a given device
 * (OEM restriction), the manager transparently switches that tab to per-command
 * execution (sh -c) so commands ALWAYS produce output.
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
    )

    private val scope = CoroutineScope(SupervisorJob() + io)
    private val sessions = ConcurrentHashMap<String, ShellSession>()
    private val buffers = ConcurrentHashMap<String, MutableList<TerminalLine>>()
    private val cwds = ConcurrentHashMap<String, String>()
    private val startDirs = ConcurrentHashMap<String, File>()
    private val ready = ConcurrentHashMap<String, Boolean>()
    private val perCommandMode = ConcurrentHashMap<String, Boolean>()

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    val tabs: StateFlow<List<Tab>> = _tabs

    private val MAX_LINES = 3000

    fun createSession(startDir: File, title: String): String {
        val id = "term-${System.currentTimeMillis()}"
        buffers[id] = mutableListOf()
        cwds[id] = startDir.absolutePath
        startDirs[id] = startDir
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
            kotlinx.coroutines.delay(200)
            detectCwd(sessionId, command)
        }
    }

    /** Fallback execution path: one sh -c process per command. */
    private suspend fun runPerCommand(sessionId: String, command: String) {
        appendLine(sessionId, TerminalLine(command, TerminalLine.Stream.STDIN))
        val cwd = File(cwds[sessionId] ?: startDirs[sessionId]?.absolutePath ?: "/")
        val result = runner.run(cwd, command, timeoutMs = 60_000)
        result.stdout.lines().filter { it.isNotBlank() }.forEach {
            appendLine(sessionId, TerminalLine(it, TerminalLine.Stream.STDOUT))
        }
        result.stderr.lines().filter { it.isNotBlank() }.forEach {
            appendLine(sessionId, TerminalLine(it, TerminalLine.Stream.STDERR))
        }
        appendLine(sessionId, TerminalLine("— exit ${result.exitCode} —", TerminalLine.Stream.SYSTEM))
    }

    private fun detectCwd(sessionId: String, command: String) {
        val trimmed = command.trim()
        if (trimmed.startsWith("cd ")) {
            val target = trimmed.removePrefix("cd").trim().trim('"', '\'')
            val base = cwds[sessionId] ?: "/"
            val resolved = File(base).resolve(if (target == "~") "." else target)
            val path = runCatching { resolved.canonicalPath }.getOrDefault(base)
            cwds[sessionId] = path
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
        ready.remove(sessionId)
        perCommandMode.remove(sessionId)
        refreshTabs()
    }

    fun killAll() {
        sessions.keys.toList().forEach { killSession(it) }
    }

    fun aliveCount(): Int = sessions.values.count { it.isAlive() }

    fun hasAny(): Boolean = sessions.isNotEmpty()

    /** Runs a quick command in the session synchronously and appends output (used by Agent terminal view). */
    private fun appendLine(id: String, line: TerminalLine) {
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
                title = sessions[id]?.let { _ -> "sh" } ?: "closed",
                cwd = cwds[id] ?: "/",
                lines = synchronized(buf) { buf.toList() },
                alive = sessions[id]?.isAlive() == true,
            )
        }
        _tabs.value = list.sortedBy { it.id }
    }
}
