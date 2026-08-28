package com.pocketforge.app.domain.model

/** API family of a provider (spec §19 pluggable providers). */
object ProviderKind {
    const val OPENAI = "openai"          // OpenAI-compatible /v1/chat/completions
    const val GEMINI = "gemini"          // Google Generative Language API
    const val ANTHROPIC = "anthropic"    // Claude Messages API

    fun normalized(raw: String?) = when (raw?.lowercase()) {
        GEMINI -> GEMINI
        ANTHROPIC -> ANTHROPIC
        else -> OPENAI
    }

    /** Only OpenAI-compatible providers currently expose native function calling; others use the universal JSON tool protocol. */
    fun supportsNativeTools(kind: String): Boolean = normalized(kind) == OPENAI

    fun labelOf(kind: String): String = when (normalized(kind)) {
        GEMINI -> "Gemini API"
        ANTHROPIC -> "Claude API"
        else -> "OpenAI Compatible"
    }
}

/** AI provider configuration (spec §19). Keys are stored encrypted (spec §20). */
data class AiProviderConfig(
    val id: Long,
    val name: String,
    val baseUrl: String,
    val apiKeyEncrypted: String,
    val apiKeyMasked: String,
    val model: String,
    val temperature: Float = 0.7f,
    val topP: Float = 1.0f,
    val maxTokens: Int = 4096,
    val timeoutSeconds: Int = 120,
    val streaming: Boolean = true,
    val isDefault: Boolean = false,
    val kind: String = ProviderKind.OPENAI,
    val systemPrompt: String = "",
)

/** Connection test result (spec §21). */
sealed interface ProviderTestResult {
    data object Connected : ProviderTestResult
    data class Failed(val kind: com.pocketforge.app.core.common.AppError.Kind, val detail: String) : ProviderTestResult
}

/** Chat domain objects (spec §18). */
data class Conversation(
    val id: Long,
    val title: String,
    val projectId: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
)

/** Workspace modes of the unified AI conversation (spec §2): chat | agent | plan. */
object MessageMode {
    const val CHAT = "chat"
    const val AGENT = "agent"
    const val PLAN = "plan"

    fun normalized(raw: String?): String = when (raw?.lowercase()) {
        AGENT -> AGENT
        PLAN -> PLAN
        else -> CHAT
    }
}

data class ChatMessage(
    val id: Long,
    val conversationId: Long,
    val role: Role,
    val content: String,
    val createdAt: Long,
    val model: String? = null,
    val sources: List<String> = emptyList(),
    val attachedFiles: List<String> = emptyList(),
    val mode: String = MessageMode.CHAT,
    val agentSessionId: Long? = null,
) {
    enum class Role { SYSTEM, USER, ASSISTANT }
}

/** Streaming event emitted while receiving an AI completion. */
sealed interface AiStreamEvent {
    data class Delta(val text: String) : AiStreamEvent
    data class ToolCall(val index: Int, val id: String, val name: String, val argumentsDelta: String) : AiStreamEvent
    data class Completed(val finishReason: String?, val usage: Usage?) : AiStreamEvent
    data class Failed(val error: com.pocketforge.app.core.common.AppError) : AiStreamEvent
}

data class Usage(val promptTokens: Int, val completionTokens: Int)

/** Outgoing chat message in OpenAI wire format (internal representation). */
data class LlmMessage(
    val role: String,
    val content: String?,
    val toolCalls: List<LlmToolCall>? = null,
    val toolCallId: String? = null,
    val name: String? = null,
)

data class LlmToolCall(val id: String, val name: String, val arguments: String)

data class LlmToolSpec(
    val name: String,
    val description: String,
    val parametersSchema: String, // JSON schema object
)
