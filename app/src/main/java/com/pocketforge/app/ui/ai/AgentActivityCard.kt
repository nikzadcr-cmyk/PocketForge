package com.pocketforge.app.ui.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.AgentActivityItem
import com.pocketforge.app.domain.model.PermissionRequest

/**
 * Agent activity timeline card (spec §4): ✓ / ⚙ / ⏳ rows, expandable to show
 * full tool-call details. Used live inside the AI Workspace conversation.
 */
@Composable
fun AgentActivityCard(
    items: List<AgentActivityItem>,
    step: Int?,
    expandedByDefault: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(expandedByDefault) }
    val running = items.any { it.state == AgentActivityItem.State.RUNNING } || step != null

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = PfShapes.card,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (running) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        ),
        modifier = modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(PfDimens.md)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
            ) {
                Icon(
                    Icons.Outlined.SmartToy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(PfDimens.sm))
                Text(
                    if (running) stringResource(R.string.agent_card_working)
                    else stringResource(R.string.agent_card_activity),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                if (step != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            "#$step",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.size(PfDimens.sm))
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    Modifier.padding(top = PfDimens.sm),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items.forEach { item ->
                        ActivityRow(item)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(item: AgentActivityItem) {
    val (iconRes, tint) = when (item.state) {
        AgentActivityItem.State.DONE -> Icons.Outlined.Check to PfColors.Success
        AgentActivityItem.State.RUNNING -> Icons.Outlined.SmartToy to MaterialTheme.colorScheme.primary
        AgentActivityItem.State.FAILED -> Icons.Outlined.Close to MaterialTheme.colorScheme.error
        AgentActivityItem.State.AWAITING_PERMISSION -> Icons.Outlined.Security to PfColors.Warning
        AgentActivityItem.State.CANCELLED -> Icons.Outlined.Delete to MaterialTheme.colorScheme.onSurfaceVariant
    }
    var showDetail by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().clickable { showDetail = !showDetail }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.state == AgentActivityItem.State.RUNNING) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(13.dp), strokeWidth = 1.6.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(iconRes, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.size(8.dp))
            Text(
                (item.toolName?.let { "$it · " } ?: "") + item.title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (item.detail.isNotBlank()) {
            val detail = if (showDetail) item.detail else item.detail.take(110)
            ForceLtr {
                Text(
                    detail,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMono,
                        fontSize = 10.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (showDetail) 12 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 22.dp, top = 2.dp)
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/** Permission gate dialog (spec §26): shown for agent tool calls needing approval. */
@Composable
fun AgentPermissionDialog(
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = PfShapes.chip,
                ) {
                    ForceLtr {
                        Text(
                            request.summary,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp),
                            modifier = Modifier.padding(PfDimens.sm),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
            TextButton(onClick = onDeny) {
                Text(stringResource(R.string.perm_deny), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

/** Small helper pill used by the composer row. */
@Composable
fun ModeChip(
    label: String,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        ),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
