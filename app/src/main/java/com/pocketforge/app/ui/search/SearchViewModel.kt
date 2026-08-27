package com.pocketforge.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.data.search.WebSearchEngine
import com.pocketforge.app.domain.model.ProjectSearchOptions
import com.pocketforge.app.domain.model.SearchHit
import com.pocketforge.app.domain.model.WebSearchHit
import com.pocketforge.app.domain.repo.FileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUi(
    val tab: Int = 0, // 0 project, 1 web
    val query: String = "",
    val busy: Boolean = false,
    val projectHits: List<SearchHit> = emptyList(),
    val fileHits: List<String> = emptyList(),
    val webHits: List<WebSearchHit> = emptyList(),
    val error: String? = null,
    val regex: Boolean = false,
    val caseSensitive: Boolean = false,
    val wholeWord: Boolean = false,
    val searched: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val projectRepo: ProjectRepositoryImpl,
    private val fileRepo: FileRepository,
    private val webSearch: WebSearchEngine,
) : ViewModel() {

    private val _ui = MutableStateFlow(SearchUi())
    val ui: StateFlow<SearchUi> = _ui

    private var projectId: Long? = null

    fun start(projectId: Long?) {
        this.projectId = projectId
    }

    fun setTab(tab: Int) {
        _ui.value = _ui.value.copy(tab = tab)
    }

    fun setQuery(q: String) {
        _ui.value = _ui.value.copy(query = q)
    }

    fun toggle(flag: String) {
        _ui.value = when (flag) {
            "regex" -> _ui.value.copy(regex = !_ui.value.regex)
            "case" -> _ui.value.copy(caseSensitive = !_ui.value.caseSensitive)
            else -> _ui.value.copy(wholeWord = !_ui.value.wholeWord)
        }
    }

    fun run() {
        val q = _ui.value.query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null)
            if (_ui.value.tab == 0) {
                val pid = projectId
                if (pid == null) {
                    _ui.value = _ui.value.copy(busy = false, error = "no project selected")
                    return@launch
                }
                val project = projectRepo.getProject(pid)
                if (project == null) {
                    _ui.value = _ui.value.copy(busy = false, error = "project missing")
                    return@launch
                }
                val hits = fileRepo.search(
                    project,
                    ProjectSearchOptions(q, _ui.value.regex, _ui.value.caseSensitive, _ui.value.wholeWord),
                )
                val fileNames = fileRepo.fileNameSearch(project, q)
                _ui.value = _ui.value.copy(busy = false, projectHits = hits, fileHits = fileNames, searched = true)
            } else {
                when (val r = webSearch.search(q)) {
                    is AppResult.Success -> _ui.value = _ui.value.copy(busy = false, webHits = r.data, searched = true)
                    is AppResult.Failure -> _ui.value = _ui.value.copy(
                        busy = false, searched = true,
                        error = "search failed: ${r.error.kind.name.lowercase()}",
                    )
                }
            }
        }
    }
}
