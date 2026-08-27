package com.pocketforge.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.ui.components.NoResultsState
import com.pocketforge.app.ui.components.PfTopBar
import com.pocketforge.app.ui.components.SearchBarField

/** Search (spec §33): project content search (regex/case/word) + real web search. */
@Composable
fun SearchScreen(
    projectId: Long?,
    onBack: () -> Unit,
    onOpenFile: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(projectId) { viewModel.start(projectId) }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(title = stringResource(R.string.nav_search), onBack = onBack)

        TabRow(selectedTabIndex = ui.tab) {
            Tab(selected = ui.tab == 0, onClick = { viewModel.setTab(0) }, text = { Text(stringResource(R.string.search_project)) })
            Tab(selected = ui.tab == 1, onClick = { viewModel.setTab(1) }, text = { Text(stringResource(R.string.search_web)) })
        }

        SearchBarField(
            query = ui.query,
            onQueryChange = viewModel::setQuery,
            onSearch = { viewModel.run() },
            hint = if (ui.tab == 0) stringResource(R.string.search_project_hint) else stringResource(R.string.search_web_hint),
        )

        if (ui.tab == 0) {
            Row(
                Modifier.padding(horizontal = PfDimens.lg),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = ui.regex,
                    onClick = { viewModel.toggle("regex") },
                    label = { Text(".*", style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = ui.caseSensitive,
                    onClick = { viewModel.toggle("case") },
                    label = { Text("Aa", style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = ui.wholeWord,
                    onClick = { viewModel.toggle("word") },
                    label = { Text(stringResource(R.string.search_whole_word), style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        ui.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(PfDimens.lg),
            )
        }

        if (ui.busy) {
            com.pocketforge.app.ui.components.LoadingState(stringResource(R.string.searching))
        } else if (ui.searched) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
                verticalArrangement = Arrangement.spacedBy(PfDimens.sm),
            ) {
                if (ui.tab == 0) {
                    if (ui.fileHits.isNotEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.search_files_matches),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(ui.fileHits) { f ->
                            Text(
                                f,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenFile(f) }
                                    .padding(vertical = 4.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (ui.projectHits.isNotEmpty()) {
                        item {
                            Spacer(Modifier.padding(vertical = 4.dp))
                            Text(
                                stringResource(R.string.search_content_matches, ui.projectHits.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(ui.projectHits) { hit ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenFile(hit.file) }
                                    .padding(vertical = 4.dp),
                            ) {
                                Text(
                                    "${hit.file}:${hit.line}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    hit.lineText.trim(),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (ui.projectHits.isEmpty() && ui.fileHits.isEmpty()) {
                        item { NoResultsState(stringResource(R.string.search_no_results)) }
                    }
                } else {
                    if (ui.webHits.isEmpty()) {
                        item { NoResultsState(stringResource(R.string.search_no_results)) }
                    } else {
                        items(ui.webHits) { hit ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(hit.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    hit.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (hit.snippet.isNotBlank()) {
                                    Text(hit.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
