package com.pocketforge.app.ui.agent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.ai.agent.AgentEngine
import com.pocketforge.app.data.repo.AgentRepositoryImpl
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.model.AgentSessionInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AgentViewModel @Inject constructor(
    private val engine: AgentEngine,
    private val agentRepo: AgentRepositoryImpl,
    private val projectRepo: ProjectRepositoryImpl,
    private val providerRepo: ProviderRepositoryImpl,
) : ViewModel() {

    val running: StateFlow<AgentEngine.RunningState?> = engine.running
    val pendingPermission = engine.pendingPermission
    val liveActivity = engine.liveActivity

    val sessions: StateFlow<List<AgentSessionInfo>> = agentRepo.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _goal = MutableStateFlow("")
    val goal: StateFlow<String> = _goal

    private val _projectName = MutableStateFlow<String?>(null)
    val projectName: StateFlow<String?> = _projectName

    private var projectId: Long? = null
    private val _pid = MutableStateFlow<Long?>(null)
    val pid: StateFlow<Long?> = _pid

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun start(projectId: Long?) {
        this.projectId = projectId
        this._pid.value = projectId
        viewModelScope.launch {
            _projectName.value = projectId?.let { projectRepo.getProject(it)?.name }
        }
    }

    fun setGoal(g: String) {
        _goal.value = g
    }

    fun launch() {
        val g = _goal.value.trim()
        if (g.isEmpty()) return
        viewModelScope.launch {
            val provider = providerRepo.defaultProvider()
            if (provider == null) {
                _error.value = "no AI provider configured — Settings → AI Providers"
                return@launch
            }
            val project = projectId?.let { projectRepo.getProject(it) }
            engine.start(project, g, provider)
        }
    }

    fun stop() = engine.stop()

    fun approve(remember: Boolean) = engine.approvePending(remember)

    fun deny() = engine.denyPending()

    fun dismissError() {
        _error.value = null
    }
}
