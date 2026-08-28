package com.pocketforge.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.data.prefs.AppSettings
import com.pocketforge.app.data.prefs.SettingsStore
import com.pocketforge.app.data.repo.ChatRepositoryImpl
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.Conversation
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.repo.ProjectRepository
import com.pocketforge.app.terminal.TerminalManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val projectsRepo: ProjectRepository,
    settingsStore: SettingsStore,
    chatRepo: ChatRepositoryImpl,
    providerRepo: ProviderRepositoryImpl,
    private val terminalManager: TerminalManager,
) : ViewModel() {

    val recentProjects: StateFlow<List<Project>> = projectsRepo.observeProjects()
        .flatMapLatest { list ->
            flowOf(list.sortedByDescending { it.updatedAt }.take(4))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pinnedProjects: StateFlow<List<Project>> = projectsRepo.observePinned()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    /** Dashboard: latest AI sessions (spec §20). */
    val recentConversations: StateFlow<List<Conversation>> = chatRepo.observeConversations(null)
        .flatMapLatest { list -> flowOf(list.take(3)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Dashboard: default AI provider status. */
    val activeProvider: StateFlow<AiProviderConfig?> = providerRepo.observeProviders()
        .flatMapLatest { list -> flowOf(list.firstOrNull { it.isDefault } ?: list.firstOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Dashboard: active terminal session count (real engine state). */
    val terminalCount: StateFlow<Int> = terminalManager.tabs
        .flatMapLatest { tabs -> flowOf(tabs.count { it.alive }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun togglePin(project: Project) {
        viewModelScope.launch { projectsRepo.setPinned(project.id, !project.isPinned) }
    }
}
