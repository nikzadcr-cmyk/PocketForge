package com.pocketforge.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.ProviderKind

/**
 * Provider editor (spec §19): name, API family (OpenAI-compatible / Gemini / Claude),
 * baseUrl, API key, model with live discovery, sampling params.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderEditorDialog(
    existing: AiProviderConfig?,
    presets: List<SettingsViewModel.Preset>,
    modelsState: SettingsViewModel.ModelsState,
    onFetchModels: (SettingsViewModel.ProviderFields) -> Unit,
    onDismiss: () -> Unit,
    onSave: (SettingsViewModel.ProviderFields, Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var fields by remember {
        mutableStateOf(
            SettingsViewModel.ProviderFields(
                name = existing?.name ?: "",
                baseUrl = existing?.baseUrl ?: "",
                model = existing?.model ?: "",
                temperature = existing?.temperature ?: 0.7f,
                topP = existing?.topP ?: 1f,
                maxTokens = existing?.maxTokens ?: 4096,
                timeoutSeconds = existing?.timeoutSeconds ?: 120,
                streaming = existing?.streaming ?: true,
                kind = existing?.kind ?: ProviderKind.OPENAI,
                systemPrompt = existing?.systemPrompt ?: "",
            )
        )
    }
    var makeDefault by remember { mutableStateOf(existing == null) }
    var showKey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (existing == null) stringResource(R.string.provider_new)
                else stringResource(R.string.provider_edit),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                // ---------- API family ----------
                Text(stringResource(R.string.provider_kind), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = fields.kind == ProviderKind.OPENAI,
                        onClick = { fields = fields.copy(kind = ProviderKind.OPENAI) },
                        label = { Text(stringResource(R.string.kind_openai), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = fields.kind == ProviderKind.GEMINI,
                        onClick = { fields = fields.copy(kind = ProviderKind.GEMINI) },
                        label = { Text(stringResource(R.string.kind_gemini), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = fields.kind == ProviderKind.ANTHROPIC,
                        onClick = { fields = fields.copy(kind = ProviderKind.ANTHROPIC) },
                        label = { Text(stringResource(R.string.kind_anthropic), style = MaterialTheme.typography.labelSmall) },
                    )
                }

                // ---------- presets ----------
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (p in presets) {
                        FilterChip(
                            selected = fields.baseUrl == p.baseUrl,
                            onClick = {
                                fields = fields.copy(name = p.name, baseUrl = p.baseUrl, model = p.model, kind = p.kind)
                            },
                            label = { Text(p.name, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                OutlinedTextField(
                    value = fields.name, onValueChange = { fields = fields.copy(name = it) },
                    label = { Text(stringResource(R.string.provider_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fields.baseUrl, onValueChange = { fields = fields.copy(baseUrl = it) },
                    label = { Text(stringResource(R.string.provider_base_url)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fields.apiKey, onValueChange = { fields = fields.copy(apiKey = it) },
                    label = {
                        Text(
                            if (existing != null && fields.apiKey.isEmpty())
                                stringResource(R.string.provider_key_keep, existing.apiKeyMasked)
                            else stringResource(R.string.provider_key)
                        )
                    },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None
                    else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )

                // ---------- model + discovery ----------
                OutlinedTextField(
                    value = fields.model, onValueChange = { fields = fields.copy(model = it) },
                    label = { Text(stringResource(R.string.provider_model)) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { onFetchModels(fields) },
                            enabled = fields.baseUrl.isNotBlank(),
                        ) {
                            Icon(
                                Icons.Outlined.CloudDownload,
                                contentDescription = stringResource(R.string.provider_fetch_models),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    modelsState.busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    modelsState.error != null -> Text(
                        stringResource(R.string.provider_models_failed, modelsState.error),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    modelsState.models.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.provider_models_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for (m in modelsState.models.take(14)) {
                                AssistChip(
                                    onClick = { fields = fields.copy(model = m) },
                                    label = { Text(m, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.provider_temperature, fields.temperature),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.Slider(
                        value = fields.temperature,
                        onValueChange = { fields = fields.copy(temperature = (it * 10).toInt() / 10f) },
                        valueRange = 0f..2f,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = fields.systemPrompt, onValueChange = { fields = fields.copy(systemPrompt = it) },
                    label = { Text(stringResource(R.string.provider_system_prompt)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "max tokens: ${fields.maxTokens}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.Slider(
                        value = fields.maxTokens.toFloat(),
                        onValueChange = { fields = fields.copy(maxTokens = (it / 128).toInt() * 128) },
                        valueRange = 256f..32768f,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "timeout: ${fields.timeoutSeconds}s",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.Slider(
                        value = fields.timeoutSeconds.toFloat(),
                        onValueChange = { fields = fields.copy(timeoutSeconds = (it / 15).toInt() * 15) },
                        valueRange = 15f..600f,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.provider_streaming), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    Switch(checked = fields.streaming, onCheckedChange = { fields = fields.copy(streaming = it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.provider_make_default), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    Switch(checked = makeDefault, onCheckedChange = { makeDefault = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(fields, makeDefault) },
                enabled = fields.name.isNotBlank() && fields.baseUrl.isNotBlank() && fields.model.isNotBlank(),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}
