package com.pocketforge.app.ui.git

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.GitStatusEntry
import com.pocketforge.app.ui.components.EmptyState
import com.pocketforge.app.ui.components.PfTopBar
import java.text.DateFormat

/** Git screen (spec §31): status, stage+commit, diff, log, branches, pull/push. */
@Composable
fun GitScreen(
    projectId: Long?,
    onBack: () -> Unit,
    viewModel: GitViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    var commitMsg by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var showDiff by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var newBranch by remember { mutableStateOf("") }

    LaunchedEffect(projectId) { viewModel.start(projectId) }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(
            title = stringResource(R.string.nav_git),
            onBack = onBack,
            actions = {
                IconButton(onClick = { viewModel.refreshPublic() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
                }
            },
        )

        if (ui.project == null) {
            EmptyState(
                title = stringResource(R.string.git_no_project),
                body = stringResource(R.string.git_no_project_body),
            )
        } else if (!ui.isRepo) {
            EmptyState(
                title = stringResource(R.string.git_not_repo),
                body = stringResource(R.string.git_not_repo_body),
                actionLabel = stringResource(R.string.git_init),
                onAction = { viewModel.initRepo() },
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
                verticalArrangement = Arrangement.spacedBy(PfDimens.md),
            ) {
                ui.error?.let { err ->
                    item {
                        Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f), shape = PfShapes.chip) {
                            Text(
                                err,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(PfDimens.sm),
                            )
                        }
                    }
                }

                // Branch chips
                if (ui.branches.isNotEmpty()) {
                    item {
                        val branchScroll = rememberScrollState()
                        Row(
                            Modifier.horizontalScroll(branchScroll),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ui.branches.forEach { b ->
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.checkout(b.removePrefix("* "), false) },
                                    label = {
                                        Text(
                                            b,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // new branch input
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                        OutlinedTextField(
                            value = newBranch,
                            onValueChange = { newBranch = it },
                            placeholder = { Text(stringResource(R.string.git_new_branch), style = MaterialTheme.typography.labelMedium) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { viewModel.checkout(newBranch, true); newBranch = "" },
                            enabled = newBranch.isNotBlank(),
                        ) { Text(stringResource(R.string.git_create_branch)) }
                    }
                }

                // Commit box
                item {
                    Card(shape = PfShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(PfDimens.lg), verticalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                            Text(
                                stringResource(R.string.git_changes, ui.status.size),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            OutlinedTextField(
                                value = commitMsg,
                                onValueChange = { commitMsg = it },
                                placeholder = { Text(stringResource(R.string.git_commit_hint)) },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                                TextButton(
                                    onClick = { viewModel.stageAllAndCommit(commitMsg); commitMsg = "" },
                                    enabled = commitMsg.isNotBlank() && !ui.busy,
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                                    Text(stringResource(R.string.git_commit_all))
                                }
                                TextButton(onClick = { showLog = !showLog; viewModel.loadLog() }) {
                                    Text(stringResource(R.string.git_log))
                                }
                                TextButton(onClick = { showDiff = !showDiff; viewModel.loadDiff() }) {
                                    Text(stringResource(R.string.git_diff))
                                }
                            }
                            if (ui.lastCommitId != null) {
                                Text(
                                    stringResource(R.string.git_committed, ui.lastCommitId!!.take(8)),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = PfColors.Success,
                                )
                            }
                        }
                    }
                }

                // Status list
                if (ui.status.isNotEmpty()) {
                    item { com.pocketforge.app.ui.components.SectionHeader(stringResource(R.string.git_working_tree)) }
                    items(ui.status) { entry ->
                        val color = when (entry.state) {
                            GitStatusEntry.State.MODIFIED -> PfColors.Warning
                            GitStatusEntry.State.ADDED -> PfColors.Success
                            GitStatusEntry.State.DELETED -> MaterialTheme.colorScheme.error
                            GitStatusEntry.State.UNTRACKED -> MaterialTheme.colorScheme.onSurfaceVariant
                            GitStatusEntry.State.CONFLICT -> MaterialTheme.colorScheme.error
                            GitStatusEntry.State.RENAMED -> PfColors.Info
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                entry.state.name.take(1),
                                style = MaterialTheme.typography.labelMedium,
                                color = color,
                                modifier = Modifier.padding(end = PfDimens.md),
                            )
                            ForceLtr {
                                Text(
                                    entry.path,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Pull / push
                item {
                    Card(shape = PfShapes.card) {
                        Column(Modifier.padding(PfDimens.lg), verticalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                            Text(stringResource(R.string.git_remote), style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(
                                value = token,
                                onValueChange = { token = it },
                                placeholder = { Text(stringResource(R.string.git_token_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                                TextButton(onClick = { viewModel.pull(token.ifBlank { null }) }, enabled = !ui.busy) {
                                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                                    Text(stringResource(R.string.git_pull))
                                }
                                TextButton(onClick = { viewModel.push(token.ifBlank { null }) }, enabled = !ui.busy) {
                                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                                    Text(stringResource(R.string.git_push))
                                }
                            }
                            Text(
                                stringResource(R.string.git_https_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (showDiff) {
                    item { com.pocketforge.app.ui.components.SectionHeader(stringResource(R.string.git_diff)) }
                    val diff = ui.diff
                    if (diff != null && diff.files.isEmpty()) {
                        item { Text(stringResource(R.string.git_no_changes), style = MaterialTheme.typography.bodySmall) }
                    } else if (diff != null) {
                        items(diff.files) { f ->
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    f.path,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                ForceLtr {
                                    Text(
                                        f.patch.take(1200),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 14,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceVariant, PfShapes.chip)
                                            .padding(PfDimens.sm),
                                    )
                                }
                            }
                        }
                    }
                }

                if (showLog) {
                    item { com.pocketforge.app.ui.components.SectionHeader(stringResource(R.string.git_log)) }
                    items(ui.log) { c ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(c.message, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${c.shortId} · ${c.author} · " + DateFormat.getDateInstance(DateFormat.SHORT).format(java.util.Date(c.time)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item { Spacer(Modifier.padding(PfDimens.xl)) }
            }
        }
    }
}

