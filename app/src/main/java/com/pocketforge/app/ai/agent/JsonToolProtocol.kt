package com.pocketforge.app.ai.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Universal JSON tool protocol used with providers that lack native function
 * calling (Gemini, Claude, GLM, Ollama and any OpenAI-compatible endpoint when
 * tools are disabled). The model is instructed to emit a fenced JSON block:
 *
 * ```json
 * {"tool": "read_file", "args": {"path": "src/Main.kt"}}
 * ```
 *
 * This parser extracts the LAST such request from an assistant message and is
 * deliberately tolerant: it accepts fenced blocks and bare objects, and falls
 * back to treating root-level keys as args when "args" is missing.
 */
object JsonToolProtocol {

    data class Call(val tool: String, val args: Map<String, String>)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Extracts the last {"tool": "...", "args"/...} request from model text, or null. */
    fun parse(text: String): Call? {
        if (text.isBlank()) return null
        val candidates = mutableListOf<String>()
        Regex("```(?:json)?\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach {
            candidates += it.groupValues[1].trim()
        }
        Regex("\\{[^{}]*\"tool\"[^{}]*\\}", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach {
            candidates += it.value
        }

        for (cand in candidates.reversed()) {
            val obj = runCatching { json.parseToJsonElement(cand).jsonObject }.getOrNull() ?: continue
            val tool = obj["tool"]?.jsonPrimitive?.content ?: continue
            if (tool.isBlank()) continue
            val argsObj = obj["args"]?.jsonObject
            val args = argsObj?.entries?.associate { (k, v) ->
                k to runCatching { v.jsonPrimitive.content }.getOrDefault(v.toString())
            } ?: emptyMap()
            val finalArgs = if (args.isEmpty() && argsObj == null) {
                obj.entries.filter { it.key != "tool" }.associate { (k, v) ->
                    k to runCatching { v.jsonPrimitive.content }.getOrDefault(v.toString())
                }
            } else args
            return Call(tool.trim(), finalArgs)
        }
        return null
    }
}
