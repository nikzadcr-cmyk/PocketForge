package com.pocketforge.app.data.repo

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.core.security.CryptoManager
import com.pocketforge.app.ai.provider.AiProvider
import com.pocketforge.app.ai.provider.AnthropicProvider
import com.pocketforge.app.ai.provider.GeminiProvider
import com.pocketforge.app.ai.provider.OpenAiCompatibleProvider
import com.pocketforge.app.data.db.AppDatabase
import com.pocketforge.app.data.db.AiProviderEntity
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.ProviderKind
import com.pocketforge.app.domain.model.ProviderTestResult
import com.pocketforge.app.domain.repo.ProviderRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private fun AiProviderEntity.toModel() = AiProviderConfig(
    id = id, name = name, baseUrl = baseUrl,
    apiKeyEncrypted = apiKeyEncrypted, apiKeyMasked = apiKeyMasked,
    model = model, temperature = temperature, topP = topP,
    maxTokens = maxTokens, timeoutSeconds = timeoutSeconds,
    streaming = streaming, isDefault = isDefault, kind = kind,
    systemPrompt = systemPrompt,
)

@Singleton
class ProviderRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val crypto: CryptoManager,
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) : ProviderRepository {

    private val dao get() = db.aiProviderDao()

    override fun observeProviders(): Flow<List<AiProviderConfig>> =
        dao.observeAll().map { list -> list.map { it.toModel() } }

    override suspend fun upsert(provider: AiProviderConfig, plainApiKey: String?): AppResult<Long> = withContext(io) {
        if (provider.name.isBlank() || provider.baseUrl.isBlank() || provider.model.isBlank()) {
            return@withContext AppResult.failure(AppError(AppError.Kind.VALIDATION, debugMessage = "name/baseUrl/model required"))
        }
        val encrypted = when {
            plainApiKey != null -> crypto.encrypt(plainApiKey)
            else -> provider.apiKeyEncrypted
        }
        val masked = crypto.mask(plainApiKey ?: crypto.decrypt(encrypted))
        val entity = AiProviderEntity(
            id = provider.id, name = provider.name.trim(), baseUrl = provider.baseUrl.trim().removeSuffix("/"),
            apiKeyEncrypted = encrypted, apiKeyMasked = masked, model = provider.model.trim(),
            temperature = provider.temperature.coerceIn(0f, 2f),
            topP = provider.topP.coerceIn(0f, 1f),
            maxTokens = provider.maxTokens.coerceIn(64, 200_000),
            timeoutSeconds = provider.timeoutSeconds.coerceIn(15, 600),
            streaming = provider.streaming,
            isDefault = provider.isDefault,
            kind = ProviderKind.normalized(provider.kind),
            systemPrompt = provider.systemPrompt,
        )
        val id = if (entity.id == 0L) dao.insert(entity) else { dao.update(entity); entity.id }
        if (provider.isDefault || dao.findDefault() == null) dao.setDefault(id)
        AppResult.success(id)
    }

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun get(id: Long): AiProviderConfig? = dao.byId(id)?.toModel()

    override suspend fun defaultProvider(): AiProviderConfig? = dao.findDefault()?.toModel()

    override suspend fun setDefault(id: Long) = dao.setDefault(id)

    override suspend fun decryptKey(provider: AiProviderConfig): String = withContext(io) {
        crypto.decrypt(provider.apiKeyEncrypted)
    }

    override suspend fun testConnection(provider: AiProviderConfig, plainApiKey: String?): ProviderTestResult =
        withContext(io) {
            try {
                val live = liveWith(provider, plainApiKey)
                // Step 1: model discovery where the API supports it.
                val models = live.listModels()
                val modelOk = when (models) {
                    is AppResult.Success -> models.data.isEmpty() || provider.model.isBlank() ||
                            models.data.any { it == provider.model || it.endsWith("/${provider.model}") }
                    else -> true // endpoint without /models — skip discovery
                }
                if (!modelOk) {
                    ProviderTestResult.Failed(AppError.Kind.MODEL_NOT_FOUND, "Model '${provider.model}' not found — use Fetch models")
                } else {
                    // Step 2: tiny real completion to prove inference works.
                    when (val probe = live.complete(listOf(com.pocketforge.app.domain.model.LlmMessage("user", "ping")), 16)) {
                        is AppResult.Success -> ProviderTestResult.Connected
                        is AppResult.Failure -> ProviderTestResult.Failed(probe.error.kind, probe.error.debugMessage ?: "probe failed")
                    }
                }
            } catch (e: java.io.IOException) {
                ProviderTestResult.Failed(AppError.Kind.NETWORK, e.message ?: "network error")
            } catch (e: Exception) {
                ProviderTestResult.Failed(AppError.Kind.UNKNOWN, e.message ?: "error")
            }
        }

    /** Fetches the model list for the editor's model-picker (spec §19 discovery). */
    suspend fun listModels(provider: AiProviderConfig, plainApiKey: String?): AppResult<List<String>> =
        withContext(io) {
            if (plainApiKey.isNullOrBlank() && provider.apiKeyEncrypted.isBlank()) {
                return@withContext AppResult.failure(AppError(AppError.Kind.VALIDATION, debugMessage = "API key required"))
            }
            runCatching { liveWith(provider, plainApiKey).listModels() }
                .getOrElse { AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = it.message, cause = it)) }
        }

    /** Builds a live [AiProvider] handle from a stored config (kind-aware). */
    suspend fun toLiveProvider(provider: AiProviderConfig): AiProvider =
        liveWith(provider, null)

    private fun liveWith(provider: AiProviderConfig, plainApiKey: String?): AiProvider {
        val key = plainApiKey ?: crypto.decrypt(provider.apiKeyEncrypted)
        return when (ProviderKind.normalized(provider.kind)) {
            ProviderKind.GEMINI -> GeminiProvider(provider.baseUrl, key, provider.model, provider.timeoutSeconds)
            ProviderKind.ANTHROPIC -> AnthropicProvider(provider.baseUrl, key, provider.model, provider.timeoutSeconds)
            else -> OpenAiCompatibleProvider(
                baseUrl = provider.baseUrl,
                apiKey = key,
                model = provider.model,
                timeoutSeconds = provider.timeoutSeconds,
                streaming = provider.streaming,
            )
        }
    }
}
