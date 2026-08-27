package com.pocketforge.app.ui.terminal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.domain.model.TerminalLine
import com.pocketforge.app.terminal.TerminalManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class TerminalUi(
    val activeSession: String? = null,
    val lines: List<TerminalLine> = emptyList(),
    val cwd: String = "/",
    val input: String = "",
    val history: List<String> = emptyList(),
    val historyIndex: Int = -1,
)

@HiltViewModel
class TerminalViewModel @Inject constructor(
    private val manager: TerminalManager,
    private val projectRepo: ProjectRepositoryImpl,
    @ApplicationContext context: android.content.Context,
) : ViewModel() {

    private val defaultDir: File = File(context.filesDir, "workspace").apply { mkdirs() }

    private val _ui = MutableStateFlow(TerminalUi())
    val ui: StateFlow<TerminalUi> = _ui

    val tabs = manager.tabs

    private var projectId: Long? = null

    fun start(projectId: Long?) {
        this.projectId = projectId
        // Auto-open one session on first entry
        if (manager.tabs.value.isEmpty()) {
            viewModelScope.launch {
                val dir = projectId?.let { projectRepo.getProject(it) }
                    ?.let { File(it.path) }
                    ?: defaultDir
                if (!dir.exists()) dir.mkdirs()
                createSession(dir)
            }
        } else {
            val first = manager.tabs.value.firstOrNull()
            _ui.value = _ui.value.copy(
                activeSession = first?.id,
                lines = first?.lines ?: emptyList(),
                cwd = first?.cwd ?: "/",
            )
        }
        viewModelScope.launch {
            manager.tabs.collect { list ->
                val activeId = _ui.value.activeSession
                val tab = list.firstOrNull { it.id == activeId }
                if (tab != null && tab.lines != _ui.value.lines) {
                    _ui.value = _ui.value.copy(lines = tab.lines, cwd = tab.cwd)
                } else if (tab == null && activeId != null && list.isNotEmpty()) {
                    val fallback = list.first()
                    _ui.value = _ui.value.copy(
                        activeSession = fallback.id, lines = fallback.lines, cwd = fallback.cwd,
                    )
                }
            }
        }
    }

    fun createSession(dir: File? = null) {
        viewModelScope.launch {
            val startDir = dir ?: projectId?.let { projectRepo.getProject(it) }?.let { File(it.path) }
                ?: defaultDir
            val id = manager.createSession(startDir, "sh")
            _ui.value = _ui.value.copy(activeSession = id, lines = emptyList(), cwd = startDir.absolutePath)
        }
    }

    fun selectTab(id: String) {
        val tab = manager.tabs.value.firstOrNull { it.id == id }
        _ui.value = _ui.value.copy(activeSession = id, lines = tab?.lines ?: emptyList(), cwd = tab?.cwd ?: "/")
    }

    fun closeTab(id: String) = manager.killSession(id)

    fun setInput(v: String) {
        _ui.value = _ui.value.copy(input = v)
    }

    fun submit() {
        val cmd = _ui.value.input
        val session = _ui.value.activeSession ?: return
        if (cmd.isBlank()) return
        manager.write(session, cmd)
        _ui.value = _ui.value.copy(
            input = "",
            history = (_ui.value.history + cmd).takeLast(100),
            historyIndex = -1,
        )
    }

    fun historyUp() {
        val h = _ui.value.history
        if (h.isEmpty()) return
        val idx = if (_ui.value.historyIndex == -1) h.size - 1 else (_ui.value.historyIndex - 1).coerceAtLeast(0)
        _ui.value = _ui.value.copy(historyIndex = idx, input = h[idx])
    }

    fun historyDown() {
        val h = _ui.value.history
        if (h.isEmpty() || _ui.value.historyIndex == -1) return
        val idx = _ui.value.historyIndex + 1
        if (idx >= h.size) {
            _ui.value = _ui.value.copy(historyIndex = -1, input = "")
        } else {
            _ui.value = _ui.value.copy(historyIndex = idx, input = h[idx])
        }
    }
}
