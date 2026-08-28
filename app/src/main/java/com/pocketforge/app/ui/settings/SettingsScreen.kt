package com.pocketforge.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.domain.model.ProviderKind
import com.pocketforge.app.domain.model.ProviderTestResult
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.ui.components.PfTopBar
import com.pocketforge.app.ui.components.SectionHeader

/** Settings (spec §34–38): appearance, language, AI providers, agent, editor, git, about. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    val providers by viewModel.providers.collectAsState()
    val testState by viewModel.testState.collectAsState()
    var editingProvider by remember { mutableStateOf<com.pocketforge.app.domain.model.AiProviderConfig?>(null) }
    var showNewProvider by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<com.pocketforge.app.domain.model.AiProviderConfig?>(null) }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(title = stringResource(R.string.nav_settings), onBack = onBack)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(PfDimens.lg),
            verticalArrangement = Arrangement.spacedBy(PfDimens.md),
        ) {
            // ---------- Appearance ----------
            SectionHeader(stringResource(R.string.settings_appearance))
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_theme), Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("dark", "light", "system").forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode.equals(mode, true),
                                onClick = { viewModel.update { it.copy(themeMode = mode.uppercase()) } },
                                label = { Text(mode, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
                Spacer(Modifier.padding(4.dp))
                Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("purple", "green", "blue", "orange").forEach { accent ->
                        FilterChip(
                            selected = settings.accent == accent,
                            onClick = { viewModel.update { it.copy(accent = accent) } },
                            label = { Text(accent, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                SettingSlider(
                    label = stringResource(R.string.settings_font_size),
                    value = settings.fontSize,
                    range = 12f..22f,
                    onChange = { viewModel.update { s -> s.copy(fontSize = it) } },
                )
                SettingSlider(
                    label = stringResource(R.string.settings_editor_font),
                    value = settings.editorFontSize,
                    range = 10f..20f,
                    onChange = { viewModel.update { s -> s.copy(editorFontSize = it) } },
                )
                SettingToggle(
                    label = stringResource(R.string.settings_glass),
                    checked = settings.glassEffect,
                    onChange = { viewModel.update { s -> s.copy(glassEffect = it) } },
                )
                SettingToggle(
                    label = stringResource(R.string.settings_haptics),
                    checked = settings.haptics,
                    onChange = { viewModel.update { s -> s.copy(haptics = it) } },
                )
            }

            // ---------- Language ----------
            SectionHeader(stringResource(R.string.settings_language))
            SettingsCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system", "en", "fa").forEach { lang ->
                        FilterChip(
                            selected = settings.language.equals(lang, true),
                            onClick = { onLanguageChanged(lang) },
                            label = {
                                Text(
                                    when (lang) {
                                        "fa" -> "فارسی"
                                        "en" -> "English"
                                        else -> stringResource(R.string.settings_lang_system)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                }
            }

            // ---------- AI Providers ----------
            SectionHeader(stringResource(R.string.settings_providers), action = {
                TextButton(onClick = { showNewProvider = true }) { Text(stringResource(R.string.action_add)) }
            })
            for (p in providers) {
                val test = testState.result[p.id]
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PfDimens.sm)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall)
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                    shape = PfShapes.chip,
                                ) {
                                    Text(
                                        ProviderKind.labelOf(p.kind),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                if (p.isDefault) {
                                    Text(
                                        stringResource(R.string.provider_default),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                "${p.baseUrl} · ${p.model}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                p.apiKeyMasked,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.pocketforge.app.core.designsystem.JetBrainsMono),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            when (test) {
                                is ProviderTestResult.Connected -> Text(
                                    stringResource(R.string.provider_connected),
                                    color = PfColors.Success,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                is ProviderTestResult.Failed -> Text(
                                    stringResource(R.string.provider_failed, test.detail.take(60)),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                else -> Unit
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(onClick = { viewModel.testProvider(p) }, enabled = testState.busyId != p.id) {
                                Text(if (testState.busyId == p.id) "…" else stringResource(R.string.provider_test))
                            }
                            Row {
                                TextButton(onClick = { viewModel.setDefault(p.id) }) {
                                    Text(stringResource(R.string.provider_set_default), style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = { editingProvider = p }) {
                                    Text(stringResource(R.string.action_edit), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = { deleteCandidate = p }) {
                                Text(stringResource(R.string.action_delete), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            if (providers.isEmpty()) {
                SettingsCard {
                    Text(
                        stringResource(R.string.provider_none_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ---------- Editor ----------
            SectionHeader(stringResource(R.string.settings_editor))
            SettingsCard {
                SettingToggle(
                    label = stringResource(R.string.settings_auto_indent),
                    checked = settings.editorAutoIndent,
                    onChange = { viewModel.update { s -> s.copy(editorAutoIndent = it) } },
                )
                SettingToggle(
                    label = stringResource(R.string.settings_auto_brackets),
                    checked = settings.editorAutocompleteBrackets,
                    onChange = { viewModel.update { s -> s.copy(editorAutocompleteBrackets = it) } },
                )
                SettingToggle(
                    label = stringResource(R.string.settings_word_wrap),
                    checked = settings.editorWordWrap,
                    onChange = { viewModel.update { s -> s.copy(editorWordWrap = it) } },
                )
            }

            // ---------- Git identity ----------
            SectionHeader(stringResource(R.string.settings_git))
            SettingsCard {
                var name by remember(settings.gitUserName) { mutableStateOf(settings.gitUserName) }
                var email by remember(settings.gitUserEmail) { mutableStateOf(settings.gitUserEmail) }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.settings_git_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text(stringResource(R.string.settings_git_email)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { viewModel.update { s -> s.copy(gitUserName = name, gitUserEmail = email) } }) {
                    Text(stringResource(R.string.action_save))
                }
            }

            // ---------- Developer mode ----------
            SectionHeader(stringResource(R.string.settings_developer))
            SettingsCard {
                SettingToggle(
                    label = stringResource(R.string.settings_developer_toggle),
                    checked = settings.developerMode,
                    onChange = { viewModel.update { s -> s.copy(developerMode = it) } },
                )
                if (settings.developerMode) {
                    val diagnostics = remember { viewModel.diagnostics() }
                    for ((k, v) in diagnostics) {
                        Row {
                            Text(
                                "$k: ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                v,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = com.pocketforge.app.core.designsystem.JetBrainsMono,
                                ),
                            )
                        }
                    }
                }
            }

            // ---------- Security / About ----------
            SectionHeader(stringResource(R.string.settings_security))
            SettingsCard {
                Text(
                    stringResource(R.string.settings_security_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionHeader(stringResource(R.string.settings_about))
            SettingsCard {
                Text("PocketForge 1.2.0", style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.settings_about_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.padding(PfDimens.xl))
        }
    }

    if (deleteCandidate != null) {
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_provider_body, deleteCandidate?.name ?: "")) },
            confirmButton = {
                TextButton(onClick = {
                    deleteCandidate?.let { viewModel.deleteProvider(it.id) }
                    deleteCandidate = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showNewProvider || editingProvider != null) {
        val modelsState by viewModel.modelsState.collectAsState()
        ProviderEditorDialog(
            existing = editingProvider,
            presets = SettingsViewModel.PRESETS,
            modelsState = modelsState,
            onFetchModels = { fields -> viewModel.fetchModels(editingProvider, fields) },
            onDismiss = {
                viewModel.clearModels()
                showNewProvider = false
                editingProvider = null
            },
            onSave = { fields, default ->
                viewModel.saveProvider(editingProvider, fields, default)
                viewModel.clearModels()
                showNewProvider = false
                editingProvider = null
            },
            onDelete = editingProvider?.let { p ->
                {
                    viewModel.deleteProvider(p.id)
                    viewModel.clearModels()
                    editingProvider = null
                }
            },
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        shape = PfShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(PfDimens.lg), verticalArrangement = Arrangement.spacedBy(PfDimens.sm), content = content)
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text("$label: ${value.toInt()}", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
        )
    }
}
