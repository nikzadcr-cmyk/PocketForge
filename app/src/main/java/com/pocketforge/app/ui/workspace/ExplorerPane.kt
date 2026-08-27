package com.pocketforge.app.ui.workspace

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketforge.app.R
import com.pocketforge.app.core.common.PathUtils
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.domain.model.FileNode

/** File Explorer tree (spec §11): create/rename/delete, lazy branches, multi-context. */
@Composable
fun ExplorerPane(
    ui: WorkspaceUi,
    expanded: Set<String>,
    onOpen: (String) -> Unit,
    onCreateFile: (String, String) -> Unit,
    onCreateFolder: (String, String) -> Unit,
    onDelete: (List<String>) -> Unit,
    onRename: (String, String) -> Unit,
    onToggle: (String) -> Unit,
) {
    var createIn by remember { mutableStateOf<String?>(null) }
    var createFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var deleteTargets by remember { mutableStateOf<List<String>?>(null) }

    ForceLtr {
        Column(
            Modifier
                .width(260.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PfDimens.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.explorer),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = PfDimens.sm),
                )
                IconButton(onClick = { createIn = ""; createFolder = false }) {
                    Icon(Icons.Outlined.NoteAdd, contentDescription = stringResource(R.string.action_new_file), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { createIn = ""; createFolder = true }) {
                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = stringResource(R.string.action_new_folder), modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            val tree = ui.tree
            if (tree == null || tree.children.isEmpty()) {
                Text(
                    stringResource(R.string.explorer_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(PfDimens.lg),
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(
                        flattenTree(tree.children, expanded, 0),
                        key = { it.path },
                    ) { (node, path, depth) ->
                        TreeRow(
                            node = node,
                            path = path,
                            depth = depth,
                            isExpanded = path in expanded,
                            isActive = path == ui.activePath,
                            onOpen = onOpen,
                            onToggle = onToggle,
                            onRename = { renameTarget = path },
                            onDelete = { deleteTargets = listOf(path) },
                        )
                    }
                }
            }
        }
    }

    createIn?.let { dir ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { createIn = null },
            title = {
                Text(if (createFolder) stringResource(R.string.action_new_folder) else stringResource(R.string.action_new_file))
            },
            text = {
                TextField(value = name, onValueChange = { name = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            if (createFolder) onCreateFolder(dir, name) else onCreateFile(dir, name)
                        }
                        createIn = null
                    },
                    enabled = name.isNotBlank(),
                ) { Text(stringResource(R.string.action_create)) }
            },
            dismissButton = { TextButton(onClick = { createIn = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    renameTarget?.let { target ->
        var name by remember { mutableStateOf(target.substringAfterLast('/')) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { TextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { onRename(target, name); renameTarget = null }, enabled = name.isNotBlank()) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    deleteTargets?.let { targets ->
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = {
                Text(stringResource(R.string.delete_body, targets.joinToString { it.substringAfterLast('/') }))
            },
            confirmButton = {
                TextButton(onClick = { onDelete(targets); deleteTargets = null }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTargets = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

data class FlatNode(val node: FileNode, val path: String, val depth: Int)

private fun flattenTree(children: List<FileNode>, expanded: Set<String>, depth: Int): List<FlatNode> {
    val out = mutableListOf<FlatNode>()
    for (child in children) {
        out += FlatNode(child, child.path, depth)
        if (child.isDirectory && child.path in expanded) {
            out += flattenTree(child.children, expanded, depth + 1)
        }
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeRow(
    node: FileNode,
    path: String,
    depth: Int,
    isExpanded: Boolean,
    isActive: Boolean,
    onOpen: (String) -> Unit,
    onToggle: (String) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surface
            )
            .combinedClickable(
                onClick = {
                    if (node.isDirectory) onToggle(path) else onOpen(path)
                },
                onLongClick = onRename,
            )
            .padding(start = (8 + depth * 14).dp, end = PfDimens.xs, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = when {
                node.isDirectory && isExpanded -> Icons.Outlined.FolderOpen
                node.isDirectory -> Icons.Outlined.Folder
                else -> Icons.Outlined.Description
            },
            contentDescription = null,
            tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Text(
            node.name,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (node.isDirectory) null else JetBrainsMono,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (node.isDirectory) {
            Text(
                if (isExpanded) "▾" else "▸",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(13.dp))
        }
    }
}
