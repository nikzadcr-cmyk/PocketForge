package com.pocketforge.app.data.repo

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.core.security.CryptoManager
import com.pocketforge.app.ai.provider.AiProvider
import com.pocketforge.app.ai.provider.OpenAiCompatibleProvider
import com.pocketforge.app.data.db.AppDatabase
import com.pocketforge.app.data.db.AiProviderEntity
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.ProviderTestResult
import com.pocketforge.app.domain.repo.ProviderRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private fun AiProviderEntity.toModel() = AiProviderConfig(
    id = id, name = name, baseUrl = baseUrl,
    apiKeyEncrypted = apiKeyEncrypted, apiKeyMasked = apiKeyMasked,
    model = model, temperature = temperature, topP = topP,
    maxTokens = maxTokens, timeoutSeconds = timeoutSeconds,
    streaming = streaming, isDefault = isDefault,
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
            val key = plainApiKey ?: crypto.decrypt(provider.apiKeyEncrypted)
            val client = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
            // Step 1: models listing (works on virtually all OpenAI-compatible endpoints)
            val url = provider.baseUrl.trimEnd('/') + "/models"
            val req = Request.Builder().url(url).get()
                .apply { if (key.isNotBlank()) header("Authorization", "Bearer $key") }
                .build()
            try {
                client.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        200 -> {
                            val bodyText = resp.body?.string().orEmpty()
                            val modelOk = runCatching {
                                val arr = Json.parseToJsonElement(bodyText).jsonObject["data"]?.jsonArray
                                arr == null || arr.isEmpty() || provider.model.isBlank() ||
                                        arr.any { it.jsonObject["id"]?.jsonPrimitive?.content == provider.model }
                            }.getOrDefault(true)
                            if (!modelOk) ProviderTestResult.Failed(AppError.Kind.MODEL_NOT_FOUND, "Model '${provider.model}' not in /models")
                            else {
                                // Step 2: tiny real completion to prove inference works
                                val probe = OpenAiCompatibleProvider(provider.baseUrl, key, provider.model, 30, false)
                                val result = probe.complete(
                                    listOf(com.pocketforge.app.domain.model.LlmMessage("user", "ping")),
                                    8
                                )
                                when (result) {
                                    is AppResult.Success -> ProviderTestResult.Connected
                                    is AppResult.Failure -> ProviderTestResult.Failed(result.error.kind, result.error.debugMessage ?: "probe failed")
                                }
                            }
                        }
                        401, 403 -> ProviderTestResult.Failed(AppError.Kind.UNAUTHORIZED, "HTTP ${resp.code} — invalid API key")
                        404 -> ProviderTestResult.Failed(AppError.Kind.NOT_FOUND, "HTTP 404 — wrong Base URL")
                        429 -> ProviderTestResult.Failed(AppError.Kind.RATE_LIMITED, "HTTP 429")
                        else -> ProviderTestResult.Failed(AppError.Kind.NETWORK, "HTTP ${resp.code}")
                    }
                }
            } catch (e: java.io.IOException) {
                ProviderTestResult.Failed(AppError.Kind.NETWORK, e.message ?: "network error")
            } catch (e: Exception) {
                ProviderTestResult.Failed(AppError.Kind.UNKNOWN, e.message ?: "error")
            }
        }

    /** Builds a live [AiProvider] handle from a stored config. */
    suspend fun toLiveProvider(provider: AiProviderConfig): AiProvider =
        OpenAiCompatibleProvider(
            baseUrl = provider.baseUrl,
            apiKey = crypto.decrypt(provider.apiKeyEncrypted),
            model = provider.model,
            timeoutSeconds = provider.timeoutSeconds,
            streaming = provider.streaming,
        )
}
