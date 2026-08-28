package com.pocketforge.app.ui.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.domain.model.FileNode
import com.pocketforge.app.domain.model.Problem
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.editor.EditorEngine
import com.pocketforge.app.editor.LanguageDef
import com.pocketforge.app.editor.SyntaxHighlighter
import com.pocketforge.app.domain.repo.FileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class OpenTab(
    val path: String,
    val name: String,
    val dirty: Boolean,
)

data class WorkspaceUi(
    val project: Project? = null,
    val tree: FileNode? = null,
    val openFiles: List<OpenTab> = emptyList(),
    val activePath: String? = null,
    val activeText: String = "",
    val cursorLine: Int = 1,
    val totalLines: Int = 1,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val expandedDirs: Set<String> = emptySet(),
    val showProblems: Boolean = false,
    val problems: List<Problem> = emptyList(),
)

@HiltViewModel
class WorkspaceViewModel @Inject constructor(
    private val projectRepo: ProjectRepositoryImpl,
    private val fileRepo: FileRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(WorkspaceUi())
    val ui: StateFlow<WorkspaceUi> = _ui

    private val _explorerVisible = MutableStateFlow(true)
    val explorerVisible: StateFlow<Boolean> = _explorerVisible

    // Engine + highlighter for the active document
    private var engine: EditorEngine? = null
    private var highlighter: SyntaxHighlighter? = null

    fun load(projectId: Long) {
        viewModelScope.launch {
            val project = projectRepo.getProject(projectId) ?: return@launch
            _ui.value = _ui.value.copy(project = project)
            refreshTree()
        }
        // Shared workspace FS (spec §10): re-scan when Terminal/Agent/tools mutate files.
        viewModelScope.launch {
            com.pocketforge.app.data.fs.WorkspaceBus.revision.collect {
                if (_ui.value.project != null) refreshTree()
            }
        }
    }

    fun toggleExplorer() {
        _explorerVisible.value = !_explorerVisible.value
    }

    fun toggleDir(path: String) {
        val cur = _ui.value.expandedDirs
        _ui.value = _ui.value.copy(
            expandedDirs = if (path in cur) cur - path else cur + path,
        )
    }

    fun refreshTree() {
        val project = _ui.value.project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val tree = fileRepo.listTree(project)
            withContext(Dispatchers.Main) {
                _ui.value = _ui.value.copy(tree = tree)
            }
        }
    }

    fun openFile(path: String) {
        val project = _ui.value.project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            when (val r = fileRepo.readText(project, path)) {
                is AppResult.Success -> withContext(Dispatchers.Main) {
                    val alreadyOpen = _ui.value.openFiles.any { it.path == path }
                    val name = path.substringAfterLast('/')
                    engine = EditorEngine(
                        initialText = r.data,
                        language = LanguageDef.forFile(name),
                        autoIndent = true,
                        autoCloseBrackets = true,
                    )
                    highlighter = SyntaxHighlighter(LanguageDef.forFile(name), SyntaxHighlighter.defaultPalette(true))
                    _ui.value = _ui.value.copy(
                        activePath = path,
                        activeText = r.data,
                        totalLines = r.data.lineCount(),
                        cursorLine = 1,
                        canUndo = false,
                        canRedo = false,
                        error = null,
                        openFiles = if (alreadyOpen) _ui.value.openFiles
                        else _ui.value.openFiles + OpenTab(path, name, dirty = false),
                    )
                }
                is AppResult.Failure -> withContext(Dispatchers.Main) {
                    _ui.value = _ui.value.copy(
                        error = when (r.error.kind) {
                            com.pocketforge.app.core.common.AppError.Kind.SECURITY -> "binary file — cannot open in editor"
                            else -> r.error.debugMessage ?: "cannot open file"
                        },
                    )
                }
            }
        }
    }

    fun closeFile(path: String) {
        val remaining = _ui.value.openFiles.filter { it.path != path }
        _ui.value = _ui.value.copy(openFiles = remaining)
        if (_ui.value.activePath == path) {
            engine = null
            highlighter = null
            val next = remaining.firstOrNull()
            _ui.value = _ui.value.copy(activePath = null, activeText = "")
            next?.let { openFile(it.path) }
        }
    }

    fun editorEngine(): EditorEngine? = engine

    fun editorHighlighter(): SyntaxHighlighter? = highlighter

    fun onTextChanged(newText: String, selStart: Int, selEnd: Int) {
        val e = engine ?: return
        val path = _ui.value.activePath ?: return
        val textChanged = e.text != newText
        if (textChanged) {
            // engine was already mutated by EditorPane before invoking this callback
        }
        _ui.value = _ui.value.copy(
            activeText = e.text,
            totalLines = e.text.lineCount(),
            cursorLine = e.currentLine(),
            canUndo = e.canUndo(),
            canRedo = e.canRedo(),
            openFiles = _ui.value.openFiles.map { if (it.path == path) it.copy(dirty = it.dirty || textChanged) else it },
        )
    }

    fun save() {
        val project = _ui.value.project ?: return
        val path = _ui.value.activePath ?: return
        val e = engine ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.value = _ui.value.copy(saving = true)
            val r = fileRepo.writeText(project, path, e.text)
            withContext(Dispatchers.Main) {
                _ui.value = _ui.value.copy(
                    saving = false,
                    error = (r as? AppResult.Failure)?.error?.debugMessage,
                    openFiles = _ui.value.openFiles.map { if (it.path == path) it.copy(dirty = false) else it },
                )
                if (r is AppResult.Success) projectRepo.touch(project.id)
            }
        }
    }

    fun undo() {
        engine?.undo()
        publishEngineState()
    }

    fun redo() {
        engine?.redo()
        publishEngineState()
    }

    fun publishEngineState() {
        val e = engine ?: return
        _ui.value = _ui.value.copy(
            activeText = e.text,
            cursorLine = e.currentLine(),
            totalLines = e.text.lineCount(),
            canUndo = e.canUndo(),
            canRedo = e.canRedo(),
        )
    }

    // ---------- explorer ops ----------

    fun createFile(parentDir: String, name: String) {
        val project = _ui.value.project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val rel = if (parentDir == "") name else "$parentDir/$name"
            val r = fileRepo.createFile(project, rel)
            withContext(Dispatchers.Main) {
                if (r is AppResult.Failure) _ui.value = _ui.value.copy(error = r.error.debugMessage)
                refreshTree()
                openFile(rel)
            }
        }
    }

    fun createFolder(parentDir: String, name: String) {
        val project = _ui.value.project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val rel = if (parentDir == "") name else "$parentDir/$name"
            val r = fileRepo.createDirectory(project, rel)
            withContext(Dispatchers.Main) {
                if (r is AppResult.Failure) _ui.value = _ui.value.copy(error = r.error.debugMessage)
                else _ui.value = _ui.value.copy(expandedDirs = _ui.value.expandedDirs + rel)
                refreshTree()
            }
        }
    }

    fun deleteEntries(paths: List<String>) {
        val project = _ui.value.project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val r = fileRepo.delete(project, paths)
            withContext(Dispatchers.Main) {
                if (r is AppResult.Failure) _ui.value = _ui.value.copy(error = r.error.debugMessage)
                paths.filter { it == _ui.value.activePath }.forEach { closeFile(it) }
                refreshTree()
            }
        }
    }

    fun renameEntry(path: String, newName: String) {
        val project = _ui.value.project ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val r = fileRepo.rename(project, path, newName)
            withContext(Dispatchers.Main) {
                if (r is AppResult.Failure) _ui.value = _ui.value.copy(error = r.error.debugMessage)
                if (path == _ui.value.activePath) closeFile(path)
                refreshTree()
            }
        }
    }

    fun toggleProblems(show: Boolean) {
        _ui.value = _ui.value.copy(showProblems = show)
    }

    /** Local quick analyzer: brackets balance + tabs/spaces heuristics (spec §56). */
    fun analyzeProblems() {
        val e = engine ?: return
        val path = _ui.value.activePath ?: return
        val problems = mutableListOf<Problem>()
        val stack = ArrayDeque<Pair<Char, Int>>()
        val pairs = mapOf(')' to '(', ']' to '[', '}' to '{')
        e.text.lines().forEachIndexed { i, line ->
            line.forEachIndexed { j, c ->
                if (c == '(' || c == '[' || c == '{') stack.addLast(c to (i + 1))
                if (pairs.containsKey(c)) {
                    if (stack.isEmpty() || stack.last().first != pairs[c]) {
                        problems += Problem(path, i + 1, j + 1, "Unbalanced '$c'", Problem.Severity.WARNING)
                    } else stack.removeLast()
                }
            }
        }
        for (rest in stack) {
            problems += Problem(path, rest.second, 1, "Unclosed '${rest.first}'", Problem.Severity.WARNING)
        }
        _ui.value = _ui.value.copy(problems = problems, showProblems = true)
    }

    fun clearError() {
        _ui.value = _ui.value.copy(error = null)
    }

    private fun String.lineCount(): Int = count { it == '\n' } + 1
}
