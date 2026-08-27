package com.pocketforge.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.core.security.CryptoManager
import com.pocketforge.app.data.prefs.AppSettings
import com.pocketforge.app.data.prefs.SettingsStore
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.ProviderTestResult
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
    )

    companion object {
        val PRESETS = listOf(
            Triple("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
            Triple("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
            Triple("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
            Triple("Ollama (local)", "http://127.0.0.1:11434/v1", "qwen2.5-coder"),
            Triple("LM Studio", "http://127.0.0.1:1234/v1", "local-model"),
        )
    }
}
