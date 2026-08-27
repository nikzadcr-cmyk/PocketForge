package com.pocketforge.app.ui.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.AgentActivityItem
import com.pocketforge.app.domain.model.PermissionRequest
import com.pocketforge.app.ui.components.EmptyState
import com.pocketforge.app.ui.components.PfTopBar
import java.text.DateFormat

/** Agent screen (spec §22–29): goal input, live activity, permission gate, stop. */
@Composable
fun AgentScreen(
    projectId: Long?,
    onBack: () -> Unit,
    onOpenTerminal: () -> Unit,
    viewModel: AgentViewModel = hiltViewModel(),
) {
    val running by viewModel.running.collectAsState()
    val activity by viewModel.liveActivity.collectAsState()
    val permission by viewModel.pendingPermission.collectAsState()
    val goal by viewModel.goal.collectAsState()
    val projectName by viewModel.projectName.collectAsState()
    val error by viewModel.error.collectAsState()

    LaunchedEffect(projectId) { viewModel.start(projectId) }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(
            title = stringResource(R.string.nav_agent),
            onBack = onBack,
            actions = {
                if (running != null) {
                    TextButton(onClick = { viewModel.stop() }) {
                        Text(stringResource(R.string.agent_stop), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
            verticalArrangement = Arrangement.spacedBy(PfDimens.sm),
        ) {
            item {
                Card(
                    shape = PfShapes.card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(PfDimens.lg), verticalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                            Icon(Icons.Outlined.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                projectName?.let { stringResource(R.string.agent_target_project, it) }
                                    ?: stringResource(R.string.agent_no_project),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = goal,
                            onValueChange = viewModel::setGoal,
                            placeholder = { Text(stringResource(R.string.agent_goal_hint)) },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                            shape = PfShapes.input,
                        )
                        if (error != null) {
                            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (running == null) {
                            androidx.compose.material3.Button(
                                onClick = { viewModel.launch() },
                                enabled = goal.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(stringResource(R.string.agent_run))
                            }
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                shape = PfShapes.chip,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(PfDimens.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
                                ) {
                                    androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text(
                                        stringResource(R.string.agent_working, (running?.step ?: 0)),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (activity.isEmpty() && running == null) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.SmartToy,
                        title = stringResource(R.string.agent_idle_title),
                        body = stringResource(R.string.agent_idle_body),
                        modifier = Modifier.sizeIn(minHeight = 240.dp),
                    )
                }
            }

            items(activity.asReversed(), key = { it.id }) { item ->
                ActivityRow(item)
            }
            item { Spacer(Modifier.size(PfDimens.xl)) }
        }
    }

    permission?.let { req ->
        PermissionDialog(
            request = req,
            onAllow = { remember -> viewModel.approve(remember) },
            onDeny = { viewModel.deny() },
        )
    }
}

@Composable
private fun ActivityRow(item: AgentActivityItem) {
    val (icon, tint) = when (item.state) {
        AgentActivityItem.State.DONE -> Icons.Outlined.Check to PfColors.Success
        AgentActivityItem.State.RUNNING -> Icons.Outlined.SmartToy to MaterialTheme.colorScheme.primary
        AgentActivityItem.State.FAILED -> Icons.Outlined.Close to MaterialTheme.colorScheme.error
        AgentActivityItem.State.AWAITING_PERMISSION -> Icons.Outlined.Security to PfColors.Warning
        AgentActivityItem.State.CANCELLED -> Icons.Outlined.Delete to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (item.toolName != null) item.toolName + " · " else "") + item.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.detail.isNotBlank()) {
                Text(
                    item.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(java.util.Date(item.at)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PermissionDialog(
    request: PermissionRequest,
    onAllow: (remember: Boolean) -> Unit,
    onDeny: () -> Unit,
) {
    var rememberChoice by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDeny,
        icon = {
            Icon(
                if (request.dangerous) Icons.Outlined.Warning else Icons.Outlined.Security,
                contentDescription = null,
                tint = if (request.dangerous) MaterialTheme.colorScheme.error else PfColors.Warning,
            )
        },
        title = { Text(stringResource(R.string.perm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                Text(
                    stringResource(R.string.perm_body, request.toolName, request.permission.name),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = PfShapes.chip) {
                    Text(
                        request.summary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(PfDimens.sm),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (request.dangerous) {
                    Text(
                        stringResource(R.string.perm_dangerous),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                    Text(stringResource(R.string.perm_remember), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAllow(rememberChoice) }) { Text(stringResource(R.string.perm_allow)) }
        },
        dismissButton = {
            TextButton(onClick = onDeny) { Text(stringResource(R.string.perm_deny), color = MaterialTheme.colorScheme.error) }
        },
    )
}
