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
 */
@Singleton
class TerminalManager @Inject constructor(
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

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    val tabs: StateFlow<List<Tab>> = _tabs

    private val MAX_LINES = 3000

    fun createSession(startDir: File, title: String): String {
        val id = "term-${System.currentTimeMillis()}"
        buffers[id] = mutableListOf()
        cwds[id] = startDir.absolutePath
        val session = ShellSession.start(
            workingDir = startDir,
            scope = scope,
            io = io,
            sink = { line -> appendLine(id, line) },
            onExit = { refreshTab(id) },
        )
        sessions[id] = session
        refreshTab(id)
        return id
    }

    fun write(sessionId: String, command: String) {
        sessions[sessionId]?.write(command)
        scope.launch(io) {
            kotlinx.coroutines.delay(200)
            detectCwd(sessionId, command)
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
            refreshTab(sessionId)
        }
    }

    fun cwdOf(sessionId: String): String = cwds[sessionId] ?: "/"

    fun killSession(sessionId: String) {
        sessions[sessionId]?.kill()
        sessions.remove(sessionId)
        buffers.remove(sessionId)
        cwds.remove(sessionId)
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
