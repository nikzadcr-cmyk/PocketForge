package com.pocketforge.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.ai.provider.OpenAiCompatibleProvider
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.data.repo.ChatRepositoryImpl
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.ChatMessage
import com.pocketforge.app.domain.model.Conversation
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.repo.FileRepository
import com.pocketforge.app.editor.LanguageDef
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatUi(
    val conversation: Conversation? = null,
    val conversations: List<Conversation> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val streamingText: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val providerName: String? = null,
    val contextSummary: String? = null,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatRepo: ChatRepositoryImpl,
    private val providerRepo: ProviderRepositoryImpl,
    private val projectRepo: ProjectRepositoryImpl,
    private val fileRepo: FileRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(ChatUi())
    val ui: StateFlow<ChatUi> = _ui

    private var projectId: Long? = null
    private var streamJob: Job? = null
    private var messagesJob: Job? = null

    init {
        viewModelScope.launch {
            chatRepo.observeConversations(null).collect { list ->
                _ui.value = _ui.value.copy(conversations = list)
            }
        }
    }

    fun start(projectId: Long?, conversationId: Long?) {
        this.projectId = projectId
        viewModelScope.launch {
            if (conversationId != null) {
                val conv = _ui.value.conversations.firstOrNull { it.id == conversationId }
                selectConversation(conversationId)
            }
            refreshContextSummary()
            refreshProviderName()
        }
    }

    private suspend fun refreshProviderName() {
        _ui.value = _ui.value.copy(providerName = providerRepo.defaultProvider()?.let { "${it.name} · ${it.model}" })
    }

    /** Gathers light project context (spec §29): tree summary + active manifest, not the whole project. */
    private suspend fun refreshContextSummary() {
        val pid = projectId ?: return
        val project = projectRepo.getProject(pid) ?: return
        val scan = projectRepo.scanProject(pid)
        _ui.value = _ui.value.copy(
            contextSummary = "${project.name} — ${scan?.language ?: project.language}" +
                    (scan?.frameworkHint?.let { " · $it" } ?: ""),
        )
    }

    fun newConversation() {
        viewModelScope.launch {
            val conv = chatRepo.newConversation(projectId, "New chat")
            _ui.value = _ui.value.copy(conversation = conv, messages = emptyList(), streamingText = "", error = null)
        }
    }

    fun selectConversation(id: Long) {
        messagesJob?.cancel()
        _ui.value = _ui.value.copy(conversation = _ui.value.conversations.firstOrNull { it.id == id })
        messagesJob = viewModelScope.launch {
            chatRepo.observeMessages(id).collect { msgs ->
                _ui.value = _ui.value.copy(messages = msgs)
            }
        }
    }

    fun renameConversation(id: Long, title: String) {
        viewModelScope.launch { chatRepo.renameConversation(id, title) }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch { chatRepo.deleteConversation(id) }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        val streamed = _ui.value.streamingText
        val conv = _ui.value.conversation
        if (streamed.isNotBlank() && conv != null) {
            viewModelScope.launch {
                val msg = chatRepo.appendMessage(conv.id, ChatMessage.Role.ASSISTANT, streamed + "\n\n_(stopped)_")
                _ui.value = _ui.value.copy(streamingText = "", busy = false, messages = _ui.value.messages + msg)
            }
        } else {
            _ui.value = _ui.value.copy(busy = false)
        }
    }

    fun send(text: String, attachments: List<String> = emptyList()) {
        val prompt = text.trim()
        if (prompt.isEmpty() || _ui.value.busy) return
        viewModelScope.launch {
            val conv = _ui.value.conversation ?: chatRepo.newConversation(projectId, prompt.take(42)).also {
                _ui.value = _ui.value.copy(conversation = it)
            }
            val userMsg = chatRepo.appendMessage(conv.id, ChatMessage.Role.USER, prompt, attached = attachments)
            _ui.value = _ui.value.copy(messages = _ui.value.messages + userMsg)

            val provider = providerRepo.defaultProvider()
            if (provider == null) {
                _ui.value = _ui.value.copy(
                    error = "no provider configured — add one in Settings → AI Providers",
                )
                return@launch
            }
            val live = providerRepo.toLiveProvider(provider) as? OpenAiCompatibleProvider
            if (live == null) {
                _ui.value = _ui.value.copy(error = "provider unavailable")
                return@launch
            }

            // Build message list with light project context (spec §29)
            val llmMessages = mutableListOf<LlmMessage>()
            if (projectId != null) {
                projectRepo.getProject(projectId!!)?.let { project ->
                    llmMessages += LlmMessage(
                        "system",
                        "You are PocketForge Chat, a senior coding assistant inside a mobile IDE. " +
                                "Project: ${project.name} (${project.language}). Answer concisely; use markdown code blocks.",
                    )
                }
            }
            val history = chatRepo.messages(conv.id).takeLast(24)
            for (m in history) {
                if (m.id == history.lastOrNull()?.id && m.role == ChatMessage.Role.USER) {
                    var content = m.content
                    if (attachments.isNotEmpty()) {
                        val parts = attachments.mapNotNull { rel ->
                            when (val r = fileRepo.readText(projectRepo.getProject(projectId ?: return@mapNotNull null) ?: return@mapNotNull null, rel)) {
                                is AppResult.Success -> "FILE: $rel\n```\n${r.data.take(4000)}\n```"
                                is AppResult.Failure -> null
                            }
                        }
                        if (parts.isNotEmpty()) content += "\n\n" + parts.joinToString("\n\n")
                    }
                    llmMessages += LlmMessage("user", content)
                } else {
                    llmMessages += LlmMessage(
                        when (m.role) {
                            ChatMessage.Role.USER -> "user"
                            ChatMessage.Role.ASSISTANT -> "assistant"
                            else -> "system"
                        },
                        m.content,
                    )
                }
            }

            _ui.value = _ui.value.copy(busy = true, streamingText = "", error = null)
            streamJob = viewModelScope.launch {
                val sb = StringBuilder()
                live.stream(
                    messages = llmMessages,
                    temperature = provider.temperature,
                    topP = provider.topP,
                    maxTokens = provider.maxTokens,
                ).collect { ev ->
                    when (ev) {
                        is AiStreamEvent.Delta -> {
                            sb.append(ev.text)
                            _ui.value = _ui.value.copy(streamingText = sb.toString())
                        }
                        is AiStreamEvent.Completed -> Unit
                        is AiStreamEvent.Failed -> {
                            _ui.value = _ui.value.copy(
                                busy = false,
                                error = describeError(ev.error),
                            )
                        }
                        else -> Unit
                    }
                }
                if (sb.isNotEmpty()) {
                    val saved = chatRepo.appendMessage(conv.id, ChatMessage.Role.ASSISTANT, sb.toString(), model = provider.model)
                    _ui.value = _ui.value.copy(busy = false, streamingText = "", messages = _ui.value.messages + saved)
                } else {
                    _ui.value = _ui.value.copy(busy = false)
                }
            }
        }
    }

    private fun describeError(error: com.pocketforge.app.core.common.AppError): String = when (error.kind) {
        com.pocketforge.app.core.common.AppError.Kind.UNAUTHORIZED -> "invalid API key (401/403)"
        com.pocketforge.app.core.common.AppError.Kind.NOT_FOUND -> "endpoint or model not found (404) — check Base URL/model"
        com.pocketforge.app.core.common.AppError.Kind.RATE_LIMITED -> "rate limited (429)"
        com.pocketforge.app.core.common.AppError.Kind.NETWORK -> "network error — ${error.debugMessage?.take(120) ?: "check connection"}"
        else -> error.debugMessage ?: error.kind.name
    }
}
