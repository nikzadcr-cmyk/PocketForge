package com.pocketforge.app.ai.provider

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.LlmToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Anthropic Claude (native Messages API, spec §19 pluggable providers).
 * Base URL: https://api.anthropic.com
 *  - chat   : POST /v1/messages   (stream:true for SSE)
 *  - models : GET  /v1/models
 * Auth: x-api-key + anthropic-version headers. System messages map to top-level "system".
 * Tool calling is not wired for Anthropic yet (text chat only).
 */
class AnthropicProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    timeoutSeconds: Int = 120,
) : AiProvider {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds.toLong().coerceAtLeast(15), TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun base() = baseUrl.trimEnd('/').removeSuffix("/v1")

    internal fun buildBody(messages: List<LlmMessage>, maxTokens: Int, stream: Boolean = false): JsonObject {
        val system = messages.filter { it.role == "system" }
            .joinToString("\n") { it.content.orEmpty() }.ifBlank { null }
        return buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens.coerceAtLeast(1))
            if (stream) put("stream", true)
            put("messages", buildJsonArray {
                for (m in messages.filter { it.role != "system" }) {
                    add(buildJsonObject {
                        put("role", if (m.role == "assistant") "assistant" else "user")
                        put("content", m.content.orEmpty())
                    })
                }
            })
            if (system != null) put("system", system)
        }
    }

    private fun request(body: JsonObject): Request =
        Request.Builder()
            .url("${base()}/v1/messages")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .build()

    override fun stream(
        messages: List<LlmMessage>,
        tools: List<LlmToolSpec>,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
    ): Flow<AiStreamEvent> = callbackFlow {
        val body = buildBody(messages, maxTokens, stream = true)
        val call = client.newCall(request(body))
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string()?.take(300)
                        trySend(AiStreamEvent.Failed(mapHttp(resp.code, err)))
                        close()
                        return
                    }
                    val source = resp.body?.source() ?: run { close(); return }
                    try {
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            val obj = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                            when (obj["type"]?.jsonPrimitive?.content) {
                                "content_block_delta" -> {
                                    val t = obj["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.content
                                    if (!t.isNullOrEmpty()) trySend(AiStreamEvent.Delta(t))
                                }
                                "message_delta" -> {
                                    val reason = obj["delta"]?.jsonObject?.get("stop_reason")?.jsonPrimitive?.content
                                    trySend(AiStreamEvent.Completed(reason ?: "end_turn", usage = null))
                                    close()
                                    return
                                }
                                "error" -> {
                                    trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NETWORK, debugMessage = data.take(200))))
                                    close()
                                    return
                                }
                            }
                        }
                        trySend(AiStreamEvent.Completed("end_turn", usage = null))
                    } catch (e: IOException) {
                        trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                    }
                    close()
                }
            }
        })
        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    override suspend fun complete(messages: List<LlmMessage>, maxTokens: Int): AppResult<String> =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request(buildBody(messages, maxTokens)))
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) AppResult.failure(mapHttp(resp.code, text.take(300)))
                        else runCatching {
                            val out = json.parseToJsonElement(text).jsonObject["content"]?.jsonArray
                                ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }
                                .orEmpty()
                            if (out.isNotBlank()) AppResult.success(out)
                            else AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed Anthropic response"))
                        }.getOrElse { AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed response")) }
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }

    override suspend fun listModels(): AppResult<List<String>> {
        val req = Request.Builder().url("${base()}/v1/models?limit=100").get()
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(req)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) AppResult.failure(mapHttp(resp.code, text.take(200)))
                        else runCatching {
                            val arr = json.parseToJsonElement(text).jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                            AppResult.success(arr.mapNotNull { el: JsonElement ->
                                el.jsonObject["id"]?.jsonPrimitive?.content
                            })
                        }.getOrElse { AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed models list")) }
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }
    }

    private fun mapHttp(code: Int, detail: String?): AppError = when {
        code == 401 || code == 403 -> AppError(AppError.Kind.UNAUTHORIZED, debugMessage = "HTTP $code — invalid API key")
        code == 404 -> AppError(AppError.Kind.NOT_FOUND, debugMessage = "HTTP 404 — model not found")
        code == 429 -> AppError(AppError.Kind.RATE_LIMITED, debugMessage = "HTTP 429")
        code == 400 -> AppError(AppError.Kind.VALIDATION, debugMessage = "HTTP 400: $detail")
        else -> AppError(AppError.Kind.NETWORK, debugMessage = "HTTP $code: $detail")
    }
}
