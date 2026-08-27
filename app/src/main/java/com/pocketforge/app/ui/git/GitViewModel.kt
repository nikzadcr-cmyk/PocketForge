package com.pocketforge.app.ui.git

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.data.git.GitManager
import com.pocketforge.app.data.prefs.SettingsStore
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.domain.model.GitCommitInfo
import com.pocketforge.app.domain.model.GitDiffResult
import com.pocketforge.app.domain.model.GitStatusEntry
import com.pocketforge.app.domain.model.Project
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GitUi(
    val project: Project? = null,
    val isRepo: Boolean = false,
    val status: List<GitStatusEntry> = emptyList(),
    val diff: GitDiffResult? = null,
    val log: List<GitCommitInfo> = emptyList(),
    val branches: List<String> = emptyList(),
    val currentBranch: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val lastCommitId: String? = null,
    val pushBlockedBySecrets: Boolean = false,
)

@HiltViewModel
class GitViewModel @Inject constructor(
    private val git: GitManager,
    private val projectRepo: ProjectRepositoryImpl,
    settingsStore: SettingsStore,
) : ViewModel() {

    private val _ui = MutableStateFlow(GitUi())
    val ui: StateFlow<GitUi> = _ui

    val settings: StateFlow<com.pocketforge.app.data.prefs.AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), com.pocketforge.app.data.prefs.AppSettings())

    private var projectId: Long? = null

    fun start(projectId: Long?) {
        this.projectId = projectId
        viewModelScope.launch {
            val project = projectId?.let { projectRepo.getProject(it) }
            _ui.value = GitUi(project = project)
            if (project != null) {
                refresh()
            }
        }
    }

    private suspend fun refresh() {
        val project = _ui.value.project ?: return
        val isRepo = git.isRepository(project)
        if (!isRepo) {
            _ui.value = _ui.value.copy(isRepo = false)
            return
        }
        val status = when (val r = git.status(project)) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> {
                _ui.value = _ui.value.copy(isRepo = true, error = r.error.debugMessage)
                return
            }
        }
        val branches = git.branches(project)
        _ui.value = _ui.value.copy(
            isRepo = true,
            status = status,
            branches = branches,
            error = null,
        )
    }

    fun initRepo() {
        val project = _ui.value.project ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            val r = git.init(project)
            projectRepo.markGitInitialized(project.id)
            _ui.value = _ui.value.copy(busy = false, isRepo = true)
            refresh()
        }
    }

    fun stageAllAndCommit(message: String) {
        val project = _ui.value.project ?: return
        if (message.isBlank()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            git.stageAll(project)
            val name = settings.value.gitUserName
            val email = settings.value.gitUserEmail
            when (val r = git.commit(project, message, name, email)) {
                is AppResult.Success -> _ui.value = _ui.value.copy(busy = false, lastCommitId = r.data)
                is AppResult.Failure -> _ui.value = _ui.value.copy(busy = false, error = r.error.debugMessage ?: "commit failed")
            }
            refresh()
        }
    }

    fun loadDiff() {
        val project = _ui.value.project ?: return
        viewModelScope.launch {
            when (val r = git.diff(project)) {
                is AppResult.Success -> _ui.value = _ui.value.copy(diff = r.data)
                is AppResult.Failure -> _ui.value = _ui.value.copy(error = r.error.debugMessage)
            }
        }
    }

    fun loadLog() {
        val project = _ui.value.project ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(log = git.log(project))
        }
    }

    fun checkout(branch: String, create: Boolean) {
        val project = _ui.value.project ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            val r = git.checkout(project, branch, create)
            _ui.value = _ui.value.copy(
                busy = false,
                error = (r as? AppResult.Failure)?.error?.debugMessage,
            )
            refresh()
        }
    }

    fun push(token: String?) {
        val project = _ui.value.project ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            val r = git.push(project, token)
            _ui.value = _ui.value.copy(
                busy = false,
                error = (r as? AppResult.Failure)?.error?.debugMessage ?: if (r is AppResult.Success) null else "push failed",
            )
        }
    }

    fun pull(token: String?) {
        val project = _ui.value.project ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            val r = git.pull(project, token)
            _ui.value = _ui.value.copy(
                busy = false,
                error = (r as? AppResult.Failure)?.error?.debugMessage,
            )
            refresh()
        }
    }

    fun refreshPublic() {
        viewModelScope.launch { refresh() }
    }

    fun clearError() {
        _ui.value = _ui.value.copy(error = null)
    }
}
