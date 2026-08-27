package com.pocketforge.app.ui.workspace

import androidx.compose.foundation.background

import android.content.ClipData
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.NavigateBefore
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.FileNode
import com.pocketforge.app.util.Haptics

/**
 * Workspace = Explorer + Editor + tab strip + tool rail (spec §8 Workspace quick access:
 * Explorer, Editor, Chat, Terminal, Problems, Git).
 */
@Composable
fun WorkspaceScreen(
    projectId: Long,
    onBack: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenGit: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPalette: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: WorkspaceViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val explorerVisible by viewModel.explorerVisible.collectAsState()

    LaunchedEffect(projectId) { viewModel.load(projectId) }

    val view = LocalView.current

    Column(Modifier.fillMaxSize()) {
        // Workspace top bar
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PfDimens.sm, vertical = PfDimens.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Text(
                ui.project?.name ?: stringResource(R.string.workspace),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { viewModel.toggleExplorer() }) {
                Icon(Icons.Outlined.Folder, contentDescription = stringResource(R.string.cd_explorer))
            }
            IconButton(onClick = onOpenTerminal) {
                Icon(Icons.Outlined.Terminal, contentDescription = stringResource(R.string.nav_terminal))
            }
            IconButton(onClick = onOpenChat) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = stringResource(R.string.nav_chat))
            }
            IconButton(onClick = onOpenAgent) {
                Icon(Icons.Outlined.SmartToy, contentDescription = stringResource(R.string.nav_agent))
            }
            IconButton(onClick = onOpenGit) {
                Icon(Icons.Outlined.AccountTree, contentDescription = stringResource(R.string.nav_git))
            }
        }

        // Open file tabs (multiple tabs, spec §12)
        if (ui.openFiles.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ui.openFiles.forEach { tab ->
                    val selected = tab.path == ui.activePath
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                        shape = PfShapes.chip,
                        modifier = Modifier
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .clickable { viewModel.openFile(tab.path) },
                    ) {
                        Row(
                            Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (tab.dirty) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .padding(end = 2.dp)
                                        .background(MaterialTheme.colorScheme.tertiary, androidx.compose.foundation.shape.CircleShape)
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                tab.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = { viewModel.closeFile(tab.path) }, modifier = Modifier.size(20.dp)) {
                                Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxSize()) {
            if (explorerVisible) {
                ExplorerPane(
                    ui = ui,
                    onOpen = { viewModel.openFile(it) },
                    onCreateFile = viewModel::createFile,
                    onCreateFolder = viewModel::createFolder,
                    onDelete = viewModel::deleteEntries,
                    onRename = viewModel::renameEntry,
                    onToggle = viewModel::toggleDir,
                    expanded = ui.expandedDirs,
                )
            }
            Box(Modifier.weight(1f)) {
                if (ui.activePath != null) {
                    EditorPane(viewModel = viewModel)
                } else {
                    com.pocketforge.app.ui.components.EmptyState(
                        icon = Icons.Outlined.InsertDriveFile,
                        title = stringResource(R.string.editor_empty_title),
                        body = stringResource(R.string.editor_empty_body),
                    )
                }
            }
        }
    }

    // Problems panel anchor (bottom sheet style)
    if (ui.showProblems) {
        ProblemsPanel(
            problems = ui.problems,
            onDismiss = { viewModel.toggleProblems(false) },
            onOpenFile = { viewModel.openFile(it) },
        )
    }
}
