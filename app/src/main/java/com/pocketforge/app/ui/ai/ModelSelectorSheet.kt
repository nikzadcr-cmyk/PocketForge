package com.pocketforge.app.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes

/**
 * Model selector (spec §14): pick provider (status dot), discover models via the
 * provider's real list-models endpoint, tap to switch the active model.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ModelSelectorSheet(
    ui: AiWorkspaceUi,
    onSelectProvider: (Long) -> Unit,
    onFetchModels: () -> Unit,
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = PfDimens.lg)) {
            Text(
                stringResource(R.string.ws_model_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = PfDimens.sm),
            )

            // Providers
            Text(
                stringResource(R.string.ws_providers),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(PfDimens.xs))
            ui.providers.forEach { provider ->
                val active = provider.id == ui.activeProvider?.id
                Surface(
                    color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = PfShapes.cardSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clickable { onSelectProvider(provider.id) },
                ) {
                    Row(
                        Modifier.padding(PfDimens.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.layout.Box(
                            Modifier
                                .size(8.dp)
                                .background(
                                    if (active) PfColors.Success else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(4.dp),
                                )
                        )
                        Spacer(Modifier.size(PfDimens.sm))
                        Column(Modifier.weight(1f)) {
                            Text(provider.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            ForceLtr {
                                Text(
                                    "${provider.model} · ${providerKindLabel(provider.kind)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMono, fontSize = 10.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (active) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            if (ui.providers.isEmpty()) {
                Text(
                    stringResource(R.string.ws_no_provider_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = PfDimens.md),
                )
            }

            Spacer(Modifier.size(PfDimens.md))

            // Models of active provider
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.ws_models),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onFetchModels, enabled = ui.activeProvider != null && !ui.modelsBusy) {
                    if (ui.modelsBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.6.dp)
                        Spacer(Modifier.size(6.dp))
                    } else {
                        Icon(
                            Icons.Outlined.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(stringResource(R.string.ws_fetch_models))
                }
            }
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .padding(bottom = PfDimens.xl),
            ) {
                items(ui.fetchedModels) { model ->
                    val current = model == ui.activeProvider?.model
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelectModel(model) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ForceLtr {
                            Text(
                                model,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 12.sp),
                                color = if (current) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (current) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Real project-file picker for composer attachments (one shared workspace FS). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPickerSheet(
    viewModel: AiWorkspaceViewModel,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadAttachables() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = PfDimens.lg)) {
            Text(
                stringResource(R.string.ws_attach_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = PfDimens.sm),
            )
            if (ui.attachables.isEmpty()) {
                Text(
                    stringResource(R.string.ws_attach_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = PfDimens.lg),
                )
            } else {
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .padding(bottom = PfDimens.xl),
                ) {
                    items(ui.attachables) { path ->
                        ForceLtr {
                            Text(
                                path,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(path) }
                                    .padding(vertical = 9.dp, horizontal = 4.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun providerKindLabel(kind: String): String = when (kind.lowercase()) {
    "gemini" -> "Gemini API"
    "anthropic" -> "Claude API"
    else -> "OpenAI Compatible"
}
