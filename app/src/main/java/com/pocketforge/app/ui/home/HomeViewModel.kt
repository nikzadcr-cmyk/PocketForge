package com.pocketforge.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.data.prefs.AppSettings
import com.pocketforge.app.data.prefs.SettingsStore
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.repo.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val projectsRepo: ProjectRepository,
    settingsStore: SettingsStore,
) : ViewModel() {

    val recentProjects: StateFlow<List<Project>> = projectsRepo.observeProjects()
        .flatMapLatest { list ->
            kotlinx.coroutines.flow.flowOf(list.sortedByDescending { it.updatedAt }.take(4))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pinnedProjects: StateFlow<List<Project>> = projectsRepo.observePinned()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun togglePin(project: Project) {
        viewModelScope.launch { projectsRepo.setPinned(project.id, !project.isPinned) }
    }
}
