package com.pocketforge.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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

/** Provider editor: name/baseUrl/key/model/temperature/topP/maxTokens/timeout/streaming (spec §19). */
@Composable
fun ProviderEditorDialog(
    existing: AiProviderConfig?,
    presets: List<Triple<String, String, String>>,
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
            )
        )
    }
    var makeDefault by remember { mutableStateOf(existing == null) }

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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    for ((name, url, model) in presets) {
                        FilterChip(
                            selected = fields.baseUrl == url,
                            onClick = { fields = fields.copy(name = name, baseUrl = url, model = model) },
                            label = { Text(name, style = MaterialTheme.typography.labelSmall) },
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
                )
                OutlinedTextField(
                    value = fields.model, onValueChange = { fields = fields.copy(model = it) },
                    label = { Text(stringResource(R.string.provider_model)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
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
