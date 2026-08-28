package com.pocketforge.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val path: String,
    val language: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val gitInitialized: Boolean = false,
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val projectId: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val content: String,
    val createdAt: Long,
    val model: String? = null,
    val sources: List<String> = emptyList(),
    val attachedFiles: List<String> = emptyList(),
    // v3: unified AI workspace — which mode produced the message + link to agent run
    val mode: String = "chat",
    val agentSessionId: Long? = null,
)

@Entity(tableName = "ai_providers")
data class AiProviderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    // v2: API family — openai | gemini | anthropic (see ProviderKind)
    val kind: String = "openai",
    // v3: per-provider system prompt override
    val systemPrompt: String = "",
)

@Entity(tableName = "agent_sessions")
data class AgentSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long?,
    val goal: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val state: String,
)

@Entity(tableName = "agent_actions")
data class AgentActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val toolName: String?,
    val title: String,
    val detail: String,
    val state: String,
    val at: Long,
)

@Entity(tableName = "agent_patches")
data class AgentPatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val filePath: String,
    val before: String,
    val after: String,
    val summary: String,
    val resolved: Boolean = false,
    val accepted: Boolean = false,
)

@Entity(tableName = "terminal_sessions")
data class TerminalSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val workingDir: String,
    val createdAt: Long,
    val lastUsedAt: Long,
)

@Entity(tableName = "app_settings")
data class AppSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val at: Long,
    val read: Boolean = false,
    val kind: String,
)
