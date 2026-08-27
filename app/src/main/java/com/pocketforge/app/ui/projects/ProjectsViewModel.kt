package com.pocketforge.app.ui.projects

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.core.security.CryptoManager
import com.pocketforge.app.data.git.GitManager
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.data.repo.TemplateScaffold
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.repo.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class ProjectsViewModel @Inject constructor(
    private val repo: ProjectRepositoryImpl,
    private val files: com.pocketforge.app.domain.repo.FileRepository,
    private val git: GitManager,
    private val crypto: CryptoManager,
) : ViewModel() {

    val projects: StateFlow<List<Project>> = repo.observeProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val templates = TemplateScaffold.TEMPLATES

    data class CreateState(val busy: Boolean = false, val error: String? = null)
    private val _createState = MutableStateFlow(CreateState())
    val createState: StateFlow<CreateState> = _createState

    data class CloneState(val busy: Boolean = false, val error: String? = null, val success: Boolean = false)
    private val _cloneState = MutableStateFlow(CloneState())
    val cloneState: StateFlow<CloneState> = _cloneState

    fun createProject(name: String, template: String) {
        viewModelScope.launch {
            _createState.value = CreateState(busy = true)
            when (val r = repo.createProject(name, template, TemplateScaffold.languageFor(template))) {
                is AppResult.Success -> _createState.value = CreateState(busy = false)
                is AppResult.Failure -> _createState.value = CreateState(busy = false, error = r.error.debugMessage)
            }
        }
    }

    fun rename(project: Project, newName: String) {
        viewModelScope.launch { repo.renameProject(project.id, newName) }
    }

    fun delete(project: Project) {
        viewModelScope.launch { repo.deleteProject(project.id) }
    }

    fun duplicate(project: Project) {
        viewModelScope.launch { repo.duplicateProject(project.id) }
    }

    fun toggleArchive(project: Project) {
        viewModelScope.launch { repo.archiveProject(project.id, !project.isArchived) }
    }

    fun togglePin(project: Project) {
        viewModelScope.launch { repo.setPinned(project.id, !project.isPinned) }
    }

    fun importZip(context: android.content.Context, uri: Uri, name: String) {
        viewModelScope.launch {
            _createState.value = CreateState(busy = true)
            runCatching {
                val tmp = File(context.cacheDir, "import-${System.currentTimeMillis()}.zip")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                } ?: error("cannot open file")
                tmp
            }.fold(
                { tmp ->
                    when (val r = repo.importZip(tmp, name.ifBlank { "Imported" })) {
                        is AppResult.Success -> _createState.value = CreateState(busy = false)
                        is AppResult.Failure -> _createState.value = CreateState(busy = false, error = r.error.debugMessage ?: "import failed")
                    }
                    tmp.delete()
                },
                { e -> _createState.value = CreateState(busy = false, error = e.message) },
            )
        }
    }

    fun cloneRepository(url: String, name: String, token: String?) {
        viewModelScope.launch {
            _cloneState.value = CloneState(busy = true)
            val cleanToken = token?.takeIf { it.isNotBlank() }
            when (val r = git.cloneRepository(url.trim(), name.ifBlank { url.substringAfterLast('/').removeSuffix(".git") }, cleanToken)) {
                is AppResult.Success -> {
                    // register the cloned directory as a project
                    val dir = r.data
                    val now = System.currentTimeMillis()
                    repo.createProjectFromDirectory(dir.path, dir.name, gitInitialized = true)
                    _cloneState.value = CloneState(busy = false, success = true)
                }
                is AppResult.Failure -> _cloneState.value = CloneState(busy = false, error = r.error.debugMessage ?: "clone failed")
            }
        }
    }

    fun clearCloneState() {
        _cloneState.value = CloneState()
    }
}
