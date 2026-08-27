package com.pocketforge.app.ai.provider

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.LlmToolSpec
import kotlinx.coroutines.flow.Flow

/**
 * Pluggable AI provider contract (spec §19).
 * New providers implement this interface and register in [ProviderRegistry] —
 * the rest of the system never changes.
 */
interface AiProvider {
    /** Streams a chat completion. Emits [AiStreamEvent]s; final event is Completed or Failed. */
    fun stream(
        messages: List<LlmMessage>,
        tools: List<LlmToolSpec> = emptyList(),
        temperature: Float,
        topP: Float,
        maxTokens: Int,
    ): Flow<AiStreamEvent>

    /** Non-streaming single-shot completion (used by connection test + titles). */
    suspend fun complete(messages: List<LlmMessage>, maxTokens: Int): AppResult<String>

    /** Lists model ids when the endpoint supports /models. Optional. */
    suspend fun listModels(): AppResult<List<String>> =
        AppResult.failure(AppError(AppError.Kind.UNKNOWN, debugMessage = "listModels not supported"))
}
