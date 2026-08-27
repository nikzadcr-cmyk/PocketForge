package com.pocketforge.app.ai.provider

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.LlmToolCall
import com.pocketforge.app.domain.model.LlmToolSpec
import com.pocketforge.app.domain.model.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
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
 * OpenAI-compatible chat-completions client with real SSE streaming and
 * function/tool calling. Works with OpenAI, Groq, OpenRouter, Together, LM
 * Studio, Ollama (/v1), vLLM and any other /v1/chat/completions endpoint.
 *
 * API keys are supplied per-request and NEVER logged (spec §20).
 */
class OpenAiCompatibleProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    timeoutSeconds: Int = 120,
    private val streaming: Boolean = true,
) : AiProvider {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds.toLong().coerceAtLeast(15), TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun endpoint(path: String) =
        baseUrl.trimEnd('/') + if (baseUrl.contains("/chat/completions")) "" else path

    // ---------- request body ----------

    internal fun buildBody(
        messages: List<LlmMessage>,
        tools: List<LlmToolSpec>,
        stream: Boolean,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
    ): JsonObject {
        val root = buildJsonObject {
            put("model", model)
            put("stream", stream)
            put("temperature", temperature.toDouble())
            put("top_p", topP.toDouble())
            put("max_tokens", maxTokens)
            put("messages", JsonArray(messages.map { msgToJson(it) }))
            if (tools.isNotEmpty()) {
                put("tools", JsonArray(tools.map { toolToJson(it) }))
            }
        }
        return root
    }

    private fun msgToJson(m: LlmMessage): JsonObject = buildJsonObject {
        put("role", m.role)
        m.content?.let { put("content", it) }
        m.toolCallId?.let { put("tool_call_id", it) }
        m.name?.let { put("name", it) }
        if (!m.toolCalls.isNullOrEmpty()) {
            put("tool_calls", JsonArray(m.toolCalls.map { tc ->
                buildJsonObject {
                    put("id", tc.id)
                    put("type", "function")
                    put("function", buildJsonObject {
                        put("name", tc.name)
                        put("arguments", tc.arguments)
                    })
                }
            }))
        }
    }

    private fun toolToJson(t: LlmToolSpec): JsonObject = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", t.name)
            put("description", t.description)
            put("parameters", json.parseToJsonElement(t.parametersSchema))
        })
    }

    private fun request(body: JsonObject, stream: Boolean): Request {
        val builder = Request.Builder()
            .url(endpoint("/v1/chat/completions"))
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        if (stream) builder.header("Accept", "text/event-stream")
        return builder.build()
    }

    // ---------- streaming ----------

    override fun stream(
        messages: List<LlmMessage>,
        tools: List<LlmToolSpec>,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
    ): Flow<AiStreamEvent> = callbackFlow {
        val useStream = streaming
        val body = buildBody(messages, tools, useStream, temperature, topP, maxTokens)
        val call = client.newCall(request(body, useStream))

        class ToolBuffer { var id = ""; var name = ""; val args = StringBuilder() }
        val toolBuffers = mutableMapOf<Int, ToolBuffer>()

        fun emitFinish(reason: String?) {
            trySend(AiStreamEvent.Completed(reason, usage = null))
            close()
        }

        fun processChunk(line: String) {
            val data = line.removePrefix("data:").trim()
            if (data.isEmpty() || data == "[DONE]") return
            val obj = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return
            val choices = obj["choices"]?.jsonArray ?: return
            if (choices.isEmpty()) return
            val choice = choices[0].jsonObject
            val delta = choice["delta"]?.jsonObject
            if (delta != null) {
                delta["content"]?.jsonPrimitive?.content?.let { text ->
                    if (text.isNotEmpty()) trySend(AiStreamEvent.Delta(text))
                }
                delta["tool_calls"]?.jsonArray?.forEach { tcElem ->
                    val tc = tcElem.jsonObject
                    val idx = tc["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                    val id = tc["id"]?.jsonPrimitive?.content.orEmpty()
                    val fn = tc["function"]?.jsonObject
                    val name = fn?.get("name")?.jsonPrimitive?.content.orEmpty()
                    val args = fn?.get("arguments")?.jsonPrimitive?.content.orEmpty()
                    val buf = toolBuffers.getOrPut(idx) { ToolBuffer() }
                    if (id.isNotEmpty() && buf.id.isEmpty()) buf.id = id
                    if (name.isNotEmpty() && buf.name.isEmpty()) buf.name = name
                    buf.args.append(args)
                    trySend(AiStreamEvent.ToolCall(idx, buf.id, buf.name, args))
                }
            }
            choice["finish_reason"]?.jsonPrimitive?.content?.let { reason ->
                if (reason != "null") emitFinish(reason)
            }
        }

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    when {
                        resp.code == 401 || resp.code == 403 -> {
                            trySend(AiStreamEvent.Failed(AppError(AppError.Kind.UNAUTHORIZED, debugMessage = "HTTP ${resp.code}")))
                            close()
                        }
                        resp.code == 404 -> {
                            trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NOT_FOUND, debugMessage = "HTTP 404 — endpoint or model not found")))
                            close()
                        }
                        resp.code == 429 -> {
                            trySend(AiStreamEvent.Failed(AppError(AppError.Kind.RATE_LIMITED, debugMessage = "HTTP 429")))
                            close()
                        }
                        !resp.isSuccessful -> {
                            val errBody = resp.body?.string()?.take(300)
                            trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NETWORK, debugMessage = "HTTP ${resp.code}: $errBody")))
                            close()
                        }
                        else -> {
                            val source = resp.body?.source() ?: run { close(); return }
                            if (useStream) {
                                try {
                                    while (true) {
                                        val line = source.readUtf8Line() ?: break
                                        if (line.startsWith("data:")) processChunk(line)
                                    }
                                } catch (e: IOException) {
                                    trySend(AiStreamEvent.Failed(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                                }
                                emitFinish(null)
                            } else {
                                val text = resp.body?.string().orEmpty()
                                parseNonStream(text)?.let { trySend(it) }
                                emitFinish("stop")
                            }
                        }
                    }
                }
            }
        })

        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    private fun parseNonStream(text: String): AiStreamEvent? {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val choice = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val content = choice["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content
        return content?.let { AiStreamEvent.Delta(it) }
    }

    // ---------- one-shot ----------

    override suspend fun complete(messages: List<LlmMessage>, maxTokens: Int): AppResult<String> =
        suspendCancellableCoroutine { cont ->
            val body = buildBody(messages, emptyList(), false, 0.2f, 1.0f, maxTokens)
            val call = client.newCall(request(body, false))
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { resp ->
                        val text = resp.body?.string().orEmpty()
                        when {
                            resp.code == 401 || resp.code == 403 -> AppResult.failure(AppError(AppError.Kind.UNAUTHORIZED, debugMessage = "HTTP ${resp.code}"))
                            resp.code == 404 -> AppResult.failure(AppError(AppError.Kind.MODEL_NOT_FOUND, debugMessage = "HTTP 404"))
                            resp.code == 429 -> AppResult.failure(AppError(AppError.Kind.RATE_LIMITED, debugMessage = "HTTP 429"))
                            resp.code == 200 -> {
                                val content = runCatching {
                                    (json.parseToJsonElement(text).jsonObject["choices"]?.jsonArray?.firstOrNull()
                                        ?.jsonObject?.get("message")?.jsonObject?.get("content"))?.jsonPrimitive?.content
                                }.getOrNull()
                                if (content != null) AppResult.success(content)
                                else AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed response"))
                            }
                            else -> AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "HTTP ${resp.code}: ${text.take(200)}"))
                        }
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }

    /** Lists models via GET /v1/models when available. */
    override suspend fun listModels(): AppResult<List<String>> {
        val builder = Request.Builder().url(baseUrl.trimEnd('/') + "/v1/models").get()
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(builder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "HTTP ${resp.code}"))
                        } else {
                            runCatching {
                                val arr = json.parseToJsonElement(text).jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                                AppResult.success(arr.mapNotNull { el: JsonElement ->
                                    el.jsonObject["id"]?.jsonPrimitive?.content
                                })
                            }.getOrElse { AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed /models")) }
                        }
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }
    }

    companion object {
        /** Extracts tool calls accumulated from stream deltas. */
        fun mergeToolCalls(events: List<AiStreamEvent.ToolCall>): List<LlmToolCall> {
            val byIndex = sortedMapOf<Int, Triple<String, String, StringBuilder>>()
            for (e in events) {
                val cur = byIndex.getOrPut(e.index) { Triple(e.id, e.name, StringBuilder()) }
                if (e.id.isNotEmpty() && cur.first.isEmpty()) byIndex[e.index] = Triple(e.id, cur.second, cur.third)
                if (e.name.isNotEmpty() && cur.second.isEmpty()) byIndex[e.index] = Triple(cur.first, e.name, cur.third)
                cur.third.append(e.argumentsDelta)
            }
            return byIndex.map { (idx, t) ->
                LlmToolCall(t.first.ifEmpty { "call_$idx" }, t.second, t.third.toString().ifBlank { "{}" })
            }
        }

        fun usageFrom(obj: JsonObject?): Usage? {
            val u = obj?.get("usage")?.jsonObject ?: return null
            val p = u["prompt_tokens"]?.jsonPrimitive?.content?.toIntOrNull() ?: return null
            val c = u["completion_tokens"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            return Usage(p, c)
        }
    }
}
