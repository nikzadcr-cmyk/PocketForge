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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Google Gemini (native Generative Language API, spec §19 pluggable providers).
 * Base URL: https://generativelanguage.googleapis.com
 *  - chat   : POST /v1beta/models/{model}:generateContent          (or :streamGenerateContent?alt=sse)
 *  - models : GET  /v1beta/models
 * Auth: x-goog-api-key header. System messages map to systemInstruction.
 * Tool calling is not wired for Gemini yet (text chat only).
 */
class GeminiProvider(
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

    private fun base() = baseUrl.trimEnd('/').removeSuffix("/v1beta").removeSuffix("/v1")

    private fun genUrl(stream: Boolean): String {
        val action = if (stream) "streamGenerateContent?alt=sse" else "generateContent"
        return "${base()}/v1beta/models/$model:$action"
    }

    private fun splitSystem(messages: List<LlmMessage>): Pair<String?, List<LlmMessage>> {
        val sys = messages.filter { it.role == "system" }.joinToString("\n") { it.content.orEmpty() }
        return sys.ifBlank { null } to messages.filter { it.role != "system" }
    }

    internal fun buildBody(
        messages: List<LlmMessage>,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
    ): JsonObject {
        val (system, rest) = splitSystem(messages)
        return buildJsonObject {
            put("contents", buildJsonArray {
                for (m in rest) {
                    add(buildJsonObject {
                        put("role", if (m.role == "assistant") "model" else "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", m.content.orEmpty()) }) })
                    })
                }
            })
            if (system != null) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) })
                })
            }
            put("generationConfig", buildJsonObject {
                put("temperature", temperature.toDouble())
                put("topP", topP.toDouble())
                put("maxOutputTokens", maxTokens)
            })
        }
    }

    private fun request(url: String, body: JsonObject): Request =
        Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("x-goog-api-key", apiKey)
            .build()

    /** Extracts concatenated text of the first candidate. */
    private fun textOf(obj: JsonObject): String = runCatching {
        obj["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }
    }.getOrNull().orEmpty()

    override fun stream(
        messages: List<LlmMessage>,
        tools: List<LlmToolSpec>,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
    ): Flow<AiStreamEvent> = callbackFlow {
        val body = buildBody(messages, temperature, topP, maxTokens)
        val call = client.newCall(request(genUrl(stream = true), body))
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
                            if (data.isEmpty() || data == "[DONE]") continue
                            val obj = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                            val text = textOf(obj)
                            if (text.isNotEmpty()) trySend(AiStreamEvent.Delta(text))
                            val finish = obj["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                                ?.get("finishReason")?.jsonPrimitive?.content
                            if (finish != null && finish != "FINISH_REASON_UNSPECIFIED") {
                                trySend(AiStreamEvent.Completed(finish, usage = null))
                                close()
                                return
                            }
                        }
                        trySend(AiStreamEvent.Completed("STOP", usage = null))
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
            val body = buildBody(messages, 0.2f, 1f, maxTokens)
            val call = client.newCall(request(genUrl(stream = false), body))
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) AppResult.failure(mapHttp(resp.code, text.take(300)))
                        else {
                            val out = runCatching { textOf(json.parseToJsonElement(text).jsonObject) }.getOrNull().orEmpty()
                            if (out.isNotBlank()) AppResult.success(out)
                            else AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed Gemini response"))
                        }
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }

    override suspend fun listModels(): AppResult<List<String>> {
        val url = "${base()}/v1beta/models?pageSize=200".toHttpUrl()
        val req = Request.Builder().url(url).get().header("x-goog-api-key", apiKey).build()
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
                            val arr = json.parseToJsonElement(text).jsonObject["models"]?.jsonArray ?: JsonArray(emptyList())
                            val names = arr.mapNotNull { el: JsonElement ->
                                val o = el.jsonObject
                                val methods = o["supportedGenerationMethods"]?.jsonArray
                                    ?.map { it.jsonPrimitive.content }.orEmpty()
                                val name = o["name"]?.jsonPrimitive?.content.orEmpty().removePrefix("models/")
                                if (name.isNotBlank() && (methods.isEmpty() || "generateContent" in methods)) name else null
                            }
                            AppResult.success(names)
                        }.getOrElse { AppResult.failure(AppError(AppError.Kind.NETWORK, debugMessage = "Malformed models list")) }
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }
    }

    private fun mapHttp(code: Int, detail: String?): AppError = when {
        code == 400 && detail?.contains("API key", ignoreCase = true) == true ->
            AppError(AppError.Kind.UNAUTHORIZED, debugMessage = "HTTP 400 — invalid API key")
        code == 401 || code == 403 -> AppError(AppError.Kind.UNAUTHORIZED, debugMessage = "HTTP $code")
        code == 404 -> AppError(AppError.Kind.NOT_FOUND, debugMessage = "HTTP 404 — model not found")
        code == 429 -> AppError(AppError.Kind.RATE_LIMITED, debugMessage = "HTTP 429")
        else -> AppError(AppError.Kind.NETWORK, debugMessage = "HTTP $code: $detail")
    }
}
