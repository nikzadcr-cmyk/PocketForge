package com.pocketforge.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.core.security.CryptoManager
import com.pocketforge.app.data.prefs.AppSettings
import com.pocketforge.app.data.prefs.SettingsStore
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.ProviderKind
import com.pocketforge.app.domain.model.ProviderTestResult
import com.pocketforge.app.core.common.AppResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProviderTestState(val busyId: Long? = null, val result: Map<Long, ProviderTestResult> = emptyMap())

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsStore: SettingsStore,
    private val providerRepo: ProviderRepositoryImpl,
    val crypto: CryptoManager,
    private val workspace: com.pocketforge.app.data.fs.WorkspaceManager,
    private val terminals: com.pocketforge.app.terminal.TerminalManager,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val providers: StateFlow<List<AiProviderConfig>> = providerRepo.observeProviders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _testState = MutableStateFlow(ProviderTestState())
    val testState: StateFlow<ProviderTestState> = _testState

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsStore.update { transform(it) } }
    }

    /** Developer Mode diagnostics (spec §25): real environment facts only. */
    fun diagnostics(): List<Pair<String, String>> {
        val wsRoot = workspace.root
        var fileCount = 0
        var totalBytes = 0L
        runCatching {
            wsRoot.walkTopDown().take(5000).forEach {
                if (it.isFile) { fileCount++; totalBytes += it.length() }
            }
        }
        val shell = com.pocketforge.app.terminal.ShellSession.SHELL_CANDIDATES
            .firstOrNull { java.io.File(it).canExecute() } ?: "/system/bin/sh"
        return listOf(
            "shell" to shell,
            "workspace" to wsRoot.absolutePath,
            "workspace files" to "$fileCount (${totalBytes / 1024} KB)",
            "terminal sessions" to "${terminals.aliveCount()} alive / ${terminals.tabs.value.size} tabs",
            "android api" to android.os.Build.VERSION.SDK_INT.toString(),
            "device" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
        )
    }

    fun setLanguage(tag: String) {
        update { it.copy(language = tag.uppercase()) }
    }

    fun saveProvider(existing: AiProviderConfig?, fields: ProviderFields, makeDefault: Boolean) {
        viewModelScope.launch {
            val p = AiProviderConfig(
                id = existing?.id ?: 0,
                name = fields.name,
                baseUrl = fields.baseUrl,
                apiKeyEncrypted = existing?.apiKeyEncrypted ?: "",
                apiKeyMasked = existing?.apiKeyMasked ?: "",
                model = fields.model,
                temperature = fields.temperature,
                topP = fields.topP,
                maxTokens = fields.maxTokens,
                timeoutSeconds = fields.timeoutSeconds,
                streaming = fields.streaming,
                isDefault = makeDefault || existing == null,
                kind = fields.kind,
                systemPrompt = fields.systemPrompt,
            )
            providerRepo.upsert(p, fields.apiKey.takeIf { it.isNotBlank() })
        }
    }

    fun deleteProvider(id: Long) {
        viewModelScope.launch { providerRepo.delete(id) }
    }

    fun setDefault(id: Long) {
        viewModelScope.launch { providerRepo.setDefault(id) }
    }

    fun testProvider(provider: AiProviderConfig) {
        viewModelScope.launch {
            _testState.value = ProviderTestState(busyId = provider.id, result = _testState.value.result - provider.id)
            val key = providerRepo.decryptKey(provider)
            val result = providerRepo.testConnection(provider, key.ifBlank { null })
            _testState.value = ProviderTestState(
                busyId = null,
                result = _testState.value.result + (provider.id to result),
            )
        }
    }

    data class ProviderFields(
        val name: String = "",
        val baseUrl: String = "",
        val apiKey: String = "",
        val model: String = "",
        val temperature: Float = 0.7f,
        val topP: Float = 1f,
        val maxTokens: Int = 4096,
        val timeoutSeconds: Int = 120,
        val streaming: Boolean = true,
        val kind: String = ProviderKind.OPENAI,
        val systemPrompt: String = "",
    )

    // ---------- model discovery (spec §19) ----------

    data class ModelsState(
        val busy: Boolean = false,
        val models: List<String> = emptyList(),
        val error: String? = null,
    )

    private val _modelsState = MutableStateFlow(ModelsState())
    val modelsState: StateFlow<ModelsState> = _modelsState

    /** Probes the provider for available models; used by the editor's model picker. */
    fun fetchModels(existing: AiProviderConfig?, fields: ProviderFields) {
        viewModelScope.launch {
            _modelsState.value = ModelsState(busy = true)
            // For an existing provider with no re-typed key, decrypt the stored one.
            val typedKey = fields.apiKey.takeIf { it.isNotBlank() }
            val key = typedKey ?: existing?.let { providerRepo.decryptKey(it) }
            val probe = AiProviderConfig(
                id = 0,
                name = fields.name.ifBlank { "probe" },
                baseUrl = fields.baseUrl,
                apiKeyEncrypted = existing?.apiKeyEncrypted ?: "",
                apiKeyMasked = "",
                model = fields.model,
                kind = fields.kind,
            )
            _modelsState.value = when (val r = providerRepo.listModels(probe, key)) {
                is AppResult.Success -> ModelsState(models = r.data.sorted())
                is AppResult.Failure -> ModelsState(error = r.error.debugMessage ?: "fetch failed")
            }
        }
    }

    fun clearModels() {
        _modelsState.value = ModelsState()
    }

    data class Preset(val name: String, val baseUrl: String, val model: String, val kind: String)

    companion object {
        val PRESETS = listOf(
            Preset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", ProviderKind.OPENAI),
            Preset("Gemini", "https://generativelanguage.googleapis.com", "gemini-2.0-flash", ProviderKind.GEMINI),
            Preset("Claude", "https://api.anthropic.com", "claude-sonnet-4-20250514", ProviderKind.ANTHROPIC),
            Preset("GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", ProviderKind.OPENAI),
            Preset("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini", ProviderKind.OPENAI),
            Preset("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", ProviderKind.OPENAI),
            Preset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", ProviderKind.OPENAI),
            Preset("Together", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo", ProviderKind.OPENAI),
            Preset("Ollama (local)", "http://127.0.0.1:11434/v1", "qwen2.5-coder", ProviderKind.OPENAI),
            Preset("LM Studio", "http://127.0.0.1:1234/v1", "local-model", ProviderKind.OPENAI),
        )
    }
}
