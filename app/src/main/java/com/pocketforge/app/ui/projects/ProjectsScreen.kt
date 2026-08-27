package com.pocketforge.app.ui.projects

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.ui.components.EmptyState
import com.pocketforge.app.ui.components.LoadingState
import com.pocketforge.app.ui.home.ProjectCard
import com.pocketforge.app.ui.components.PfTopBar
import java.text.DateFormat

/** Projects (spec §10): create / rename / delete / duplicate / archive / pin / import / clone. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(
    onOpenProject: (Long) -> Unit,
    onOpenGit: () -> Unit,
    viewModel: ProjectsViewModel = hiltViewModel(),
) {
    val projects by viewModel.projects.collectAsState()
    val createState by viewModel.createState.collectAsState()
    val context = LocalContext.current

    var showCreate by remember { mutableStateOf(false) }
    var showClone by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }

    // Keep latest uri in state for the import dialog flow
    var pendingZip by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pendingZip = uri
        if (uri != null) showImport = true
    }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(
            title = stringResource(R.string.nav_projects),
            actions = {
                TextButton(onClick = { showClone = true }) {
                    Text(stringResource(R.string.action_clone_repo))
                }
                TextButton(onClick = { pickZip.launch("application/zip") }) {
                    Text(stringResource(R.string.action_import_zip))
                }
                TextButton(onClick = { showCreate = true }) {
                    Text(stringResource(R.string.action_new_project))
                }
            },
        )

        if (createState.busy) {
            LoadingState(stringResource(R.string.working))
        } else if (projects.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.projects_empty_title),
                body = stringResource(R.string.projects_empty_body),
                actionLabel = stringResource(R.string.action_new_project),
                onAction = { showCreate = true },
            )
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
                verticalArrangement = Arrangement.spacedBy(PfDimens.sm),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(projects, key = { it.id }) { project ->
                    ProjectRow(
                        project = project,
                        onClick = { onOpenProject(project.id) },
                        viewModel = viewModel,
                    )
                }
                item { Spacer(Modifier.height(PfDimens.xl)) }
            }
        }
    }

    if (showCreate) {
        CreateProjectDialog(
            templates = viewModel.templates,
            busy = createState.busy,
            error = createState.error,
            onDismiss = { showCreate = false; viewModel.clearCloneState() },
            onCreate = { name, template ->
                viewModel.createProject(name, template)
                showCreate = false
            },
        )
    }
    if (showClone) {
        CloneDialog(
            busy = viewModel.cloneState.collectAsState().value.busy,
            error = viewModel.cloneState.collectAsState().value.error,
            onDismiss = { showClone = false; viewModel.clearCloneState() },
            onClone = { url, name, token ->
                viewModel.cloneRepository(url, name, token)
                showClone = false
            },
        )
    }
    if (showImport && pendingZip != null) {
        ImportNameDialog(
            onDismiss = { showImport = false; pendingZip = null },
            onImport = { name ->
                viewModel.importZip(context, pendingZip!!, name)
                showImport = false
                pendingZip = null
            },
        )
    }
}

@Composable
private fun ProjectRow(
    project: Project,
    onClick: () -> Unit,
    viewModel: ProjectsViewModel,
) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renameTo by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PfShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            Modifier.padding(PfDimens.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PfDimens.md),
        ) {
            Column(
                Modifier.weight(1f).clickable(onClick = onClick),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                    Text(project.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (project.isPinned) {
                        Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    if (project.isArchived) {
                        Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "${project.language} · " + DateFormat.getDateInstance(DateFormat.SHORT).format(java.util.Date(project.updatedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.cd_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_rename)) },
                    onClick = { menu = false; renameTo = project.name },
                    leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_duplicate)) },
                    onClick = { menu = false; viewModel.duplicate(project) },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                )
                DropdownMenuItem(
                    text = { Text(if (project.isPinned) stringResource(R.string.action_unpin) else stringResource(R.string.action_pin)) },
                    onClick = { menu = false; viewModel.togglePin(project) },
                    leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                )
                DropdownMenuItem(
                    text = { Text(if (project.isArchived) stringResource(R.string.action_unarchive) else stringResource(R.string.action_archive)) },
                    onClick = { menu = false; viewModel.toggleArchive(project) },
                    leadingIcon = { Icon(Icons.Outlined.Archive, null) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; confirmDelete = true },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_project_title)) },
            text = { Text(stringResource(R.string.delete_project_body, project.name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete(project) }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    renameTo?.let { current ->
        var text by remember { mutableStateOf(current) }
        AlertDialog(
            onDismissRequest = { renameTo = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { viewModel.rename(project, text); renameTo = null }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = { TextButton(onClick = { renameTo = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CreateProjectDialog(
    templates: List<String>,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(templates.firstOrNull() ?: "basic") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_project_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PfDimens.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.project_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.template), style = MaterialTheme.typography.labelMedium)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(PfDimens.xs),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    for (t in templates) {
                        val label = com.pocketforge.app.data.repo.TemplateScaffold.templateDisplayName(t)
                        androidx.compose.material3.FilterChip(
                            selected = selected == t,
                            onClick = { selected = t },
                            label = { Text(label) },
                        )
                    }
                }
                if (!error.isNullOrBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, selected) },
                enabled = name.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.action_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
internal fun CloneDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onClone: (String, String, String?) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.clone_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PfDimens.md)) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text(stringResource(R.string.clone_url)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.project_name_optional)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    label = { Text(stringResource(R.string.clone_token)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.clone_https_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!error.isNullOrBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (busy) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onClone(url, name, token.ifBlank { null }) }, enabled = url.startsWith("http") && !busy) {
                Text(stringResource(R.string.action_clone))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
internal fun ImportNameDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PfDimens.md)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.project_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onImport(name) }) { Text(stringResource(R.string.action_import)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
