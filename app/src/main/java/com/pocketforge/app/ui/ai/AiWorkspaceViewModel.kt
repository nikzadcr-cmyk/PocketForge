package com.pocketforge.app.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketforge.app.ai.agent.AgentEngine
import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.data.repo.AgentRepositoryImpl
import com.pocketforge.app.data.repo.ChatRepositoryImpl
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.data.search.WebSearchEngine
import com.pocketforge.app.data.fs.WorkspaceManager
import com.pocketforge.app.domain.model.AgentActivityItem
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.ChatMessage
import com.pocketforge.app.domain.model.Conversation
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.MessageMode
import com.pocketforge.app.domain.model.WebSearchHit
import com.pocketforge.app.domain.repo.FileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One workspace, three modes (spec §2): Chat answers, Agent acts, Plan proposes. */
enum class WorkspaceMode { CHAT, AGENT, PLAN }

data class SearchUiState(
    val busy: Boolean = false,
    val hits: List<WebSearchHit> = emptyList(),
    val query: String = "",
)

data class AiWorkspaceUi(
    val conversation: Conversation? = null,
    val conversations: List<Conversation> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val mode: WorkspaceMode = WorkspaceMode.CHAT,
    val streamingText: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val providers: List<AiProviderConfig> = emptyList(),
    val activeProvider: AiProviderConfig? = null,
    val fetchedModels: List<String> = emptyList(),
    val modelsBusy: Boolean = false,
    val webSearch: Boolean = false,
    val search: SearchUiState = SearchUiState(),
    val agentRunning: AgentEngine.RunningState? = null,
    val liveActivity: List<AgentActivityItem> = emptyList(),
    val pendingPermission: com.pocketforge.app.domain.model.PermissionRequest? = null,
    val contextSummary: String? = null,
    val projectName: String? = null,
    val attachments: List<String> = emptyList(),
    val attachables: List<String> = emptyList(),
)

@HiltViewModel
class AiWorkspaceViewModel @Inject constructor(
    private val chatRepo: ChatRepositoryImpl,
    private val providerRepo: ProviderRepositoryImpl,
    private val projectRepo: ProjectRepositoryImpl,
    private val agentRepo: AgentRepositoryImpl,
    private val fileRepo: FileRepository,
    private val engine: AgentEngine,
    private val webSearch: WebSearchEngine,
    private val workspace: WorkspaceManager,
) : ViewModel() {

    private val _ui = MutableStateFlow(AiWorkspaceUi())
    val ui: StateFlow<AiWorkspaceUi> = _ui

    private var projectId: Long? = null
    private var streamJob: Job? = null
    private var messagesJob: Job? = null

    init {
        viewModelScope.launch {
            chatRepo.observeConversations(null).collect { list ->
                _ui.value = _ui.value.copy(conversations = list)
            }
        }
        viewModelScope.launch {
            providerRepo.observeProviders().collect { providers ->
                val activeId = _ui.value.activeProvider?.id
                val active = providers.firstOrNull { it.id == activeId }
                    ?: providers.firstOrNull { it.isDefault }
                    ?: providers.firstOrNull()
                _ui.value = _ui.value.copy(providers = providers, activeProvider = active)
            }
        }
        viewModelScope.launch {
            engine.running.collect { running ->
                _ui.value = _ui.value.copy(
                    agentRunning = running,
                    busy = running != null && _ui.value.mode == WorkspaceMode.AGENT,
                )
            }
        }
        viewModelScope.launch {
            engine.liveActivity.collect { activity ->
                _ui.value = _ui.value.copy(liveActivity = activity)
            }
        }
        viewModelScope.launch {
            engine.pendingPermission.collect { req ->
                _ui.value = _ui.value.copy(pendingPermission = req)
            }
        }
        viewModelScope.launch {
            engine.events.collect { finished ->
                // Persist the agent's final answer INTO the same conversation.
                val convId = finished.conversationId ?: return@collect
                val msg = chatRepo.appendMessage(
                    convId,
                    ChatMessage.Role.ASSISTANT,
                    finished.finalText,
                    model = _ui.value.activeProvider?.model,
                    mode = MessageMode.AGENT,
                    agentSessionId = finished.sessionId,
                )
                if (_ui.value.conversation?.id == convId) {
                    _ui.value = _ui.value.copy(messages = _ui.value.messages + msg, busy = false)
                }
            }
        }
    }

    fun start(projectId: Long?, conversationId: Long?, initialMode: WorkspaceMode?) {
        this.projectId = projectId
        viewModelScope.launch {
            refreshContext()
            if (conversationId != null) {
                selectConversation(conversationId)
            }
            if (initialMode != null) setMode(initialMode)
        }
    }

    private suspend fun refreshContext() {
        val pid = projectId
        if (pid == null || pid <= 0) {
            _ui.value = _ui.value.copy(contextSummary = null, projectName = null)
            return
        }
        val project = projectRepo.getProject(pid) ?: return
        val scan = projectRepo.scanProject(pid)
        _ui.value = _ui.value.copy(
            contextSummary = "${project.name} — ${scan?.language ?: project.language}" +
                    (scan?.frameworkHint?.let { " · $it" } ?: ""),
            projectName = project.name,
        )
    }

    fun setMode(mode: WorkspaceMode) {
        _ui.value = _ui.value.copy(mode = mode, error = null)
    }

    fun newConversation() {
        viewModelScope.launch {
            val conv = chatRepo.newConversation(projectId?.takeIf { it > 0 }, "New session")
            _ui.value = _ui.value.copy(
                conversation = conv, messages = emptyList(), streamingText = "", error = null,
            )
        }
    }

    fun selectConversation(id: Long) {
        _ui.value = _ui.value.copy(conversation = _ui.value.conversations.firstOrNull { it.id == id })
        messagesJob?.cancel()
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

    fun toggleWebSearch() {
        _ui.value = _ui.value.copy(webSearch = !_ui.value.webSearch)
    }

    fun addAttachment(relativePath: String) {
        if (relativePath.isNotBlank() && relativePath !in _ui.value.attachments) {
            _ui.value = _ui.value.copy(attachments = _ui.value.attachments + relativePath)
        }
    }

    /** Flattens the project tree into pickable relative paths (attachment sheet). */
    fun loadAttachables() {
        val pid = projectId?.takeIf { it > 0 } ?: return
        viewModelScope.launch {
            val project = projectRepo.getProject(pid) ?: return@launch
            val tree = workspace.listTree(project, maxEntries = 800)
            val flat = mutableListOf<String>()
            fun walk(node: com.pocketforge.app.domain.model.FileNode) {
                if (node.isDirectory) node.children.forEach { walk(it) }
                else flat += node.path
            }
            walk(tree)
            _ui.value = _ui.value.copy(attachables = flat.sorted())
        }
    }

    fun removeAttachment(relativePath: String) {
        _ui.value = _ui.value.copy(attachments = _ui.value.attachments - relativePath)
    }

    fun stopStreaming() {
        streamJob?.cancel()
        if (_ui.value.agentRunning != null) {
            engine.stop()
            return
        }
        val streamed = _ui.value.streamingText
        val conv = _ui.value.conversation
        if (streamed.isNotBlank() && conv != null) {
            viewModelScope.launch {
                chatRepo.appendMessage(
                    conv.id, ChatMessage.Role.ASSISTANT, streamed + "\n\n_(stopped)_",
                    mode = modeConstant(),
                )
                _ui.value = _ui.value.copy(streamingText = "", busy = false)
            }
        } else {
            _ui.value = _ui.value.copy(busy = false)
        }
    }

    private fun modeConstant(): String = when (_ui.value.mode) {
        WorkspaceMode.AGENT -> MessageMode.AGENT
        WorkspaceMode.PLAN -> MessageMode.PLAN
        else -> MessageMode.CHAT
    }

    // ---------------- model selector ----------------

    fun setActiveProvider(id: Long) {
        val p = _ui.value.providers.firstOrNull { it.id == id } ?: return
        _ui.value = _ui.value.copy(activeProvider = p, fetchedModels = emptyList())
        viewModelScope.launch { providerRepo.setDefault(id) }
    }

    fun fetchModels() {
        val provider = _ui.value.activeProvider ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(modelsBusy = true, fetchedModels = emptyList())
            val key = runCatching { providerRepo.decryptKey(provider) }.getOrDefault("")
            _ui.value = when (val r = providerRepo.listModels(provider, key.ifBlank { null })) {
                is AppResult.Success -> _ui.value.copy(modelsBusy = false, fetchedModels = r.data)
                is AppResult.Failure -> _ui.value.copy(
                    modelsBusy = false,
                    error = friendlyModelError(r.error),
                )
            }
        }
    }

    fun setModel(model: String) {
        val provider = _ui.value.activeProvider ?: return
        viewModelScope.launch {
            providerRepo.upsert(provider.copy(model = model), null)
            _ui.value = _ui.value.copy(activeProvider = provider.copy(model = model))
        }
    }

    private fun friendlyModelError(error: AppError): String = when (error.kind) {
        AppError.Kind.UNAUTHORIZED -> "invalid API key (401/403)"
        AppError.Kind.NOT_FOUND -> "models endpoint not found (404)"
        AppError.Kind.RATE_LIMITED -> "rate limited (429)"
        else -> error.debugMessage?.take(140) ?: "model list unavailable"
    }

    // ---------------- send ----------------

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || _ui.value.busy) return
        when (_ui.value.mode) {
            WorkspaceMode.AGENT -> runAgent(prompt)
            WorkspaceMode.PLAN -> sendPlan(prompt)
            WorkspaceMode.CHAT -> sendChat(prompt)
        }
    }

    /** Hand-off: chat suggestion or plan turns into an agent run — same conversation. */
    fun runInAgent(goalText: String) {
        if (_ui.value.agentRunning != null) return
        _ui.value = _ui.value.copy(mode = WorkspaceMode.AGENT)
        runAgent(goalText.trim())
    }

    private fun appendLocal(msg: ChatMessage) {
        _ui.value = _ui.value.copy(messages = _ui.value.messages + msg)
    }

    private suspend fun ensureConversation(): Conversation {
        _ui.value.conversation?.let { return it }
        val conv = chatRepo.newConversation(projectId?.takeIf { it > 0 }, "New session")
        _ui.value = _ui.value.copy(conversation = conv)
        return conv
    }

    private suspend fun buildAttachmentsContent(): String {
        val pid = projectId?.takeIf { it > 0 } ?: return ""
        val project = projectRepo.getProject(pid) ?: return ""
        return _ui.value.attachments.mapNotNull { rel ->
            when (val r = fileRepo.readText(project, rel)) {
                is AppResult.Success -> "FILE: $rel\n```\n${r.data.take(4000)}\n```"
                is AppResult.Failure -> null
            }
        }.joinToString("\n\n")
    }

    private fun runAgent(goal: String) {
        viewModelScope.launch {
            val provider = _ui.value.activeProvider ?: providerRepo.defaultProvider()
            if (provider == null) {
                _ui.value = _ui.value.copy(
                    error = "no AI provider configured — add one in Settings → AI Providers",
                )
                return@launch
            }
            val conv = ensureConversation()
            val userMsg = chatRepo.appendMessage(
                conv.id, ChatMessage.Role.USER, goal, attached = _ui.value.attachments, mode = MessageMode.AGENT,
            )
            appendLocal(userMsg)
            _ui.value = _ui.value.copy(busy = true, error = null, attachments = emptyList())
            val project = projectId?.takeIf { it > 0 }?.let { projectRepo.getProject(it) }
            engine.start(project, goal, provider, conversationId = conv.id)
        }
    }

    private fun sendChat(prompt: String) {
        viewModelScope.launch {
            val conv = ensureConversation()
            val provider = _ui.value.activeProvider ?: providerRepo.defaultProvider()
            if (provider == null) {
                _ui.value = _ui.value.copy(
                    error = "no AI provider configured — add one in Settings → AI Providers",
                )
                return@launch
            }
            val userMsg = chatRepo.appendMessage(
                conv.id, ChatMessage.Role.USER, prompt, attached = _ui.value.attachments, mode = MessageMode.CHAT,
            )
            appendLocal(userMsg)
            _ui.value = _ui.value.copy(busy = true, streamingText = "", error = null)
            val live = providerRepo.toLiveProvider(provider)

            val llmMessages = mutableListOf<LlmMessage>()
            val sys = buildString {
                append(provider.systemPrompt.ifBlank { "" })
                if (isNotBlank()) append("\n\n")
                append(
                    "You are PocketForge AI, a senior coding assistant inside a mobile IDE. " +
                            "Answer concisely; use markdown code blocks. " +
                            "If a task requires modifying the project, offer to continue in Agent mode.",
                )
                projectId?.takeIf { it > 0 }?.let { pid ->
                    projectRepo.getProject(pid)?.let { project ->
                        append("\nActive project: ${project.name} (${project.language}).")
                    }
                }
            }
            if (sys.isNotBlank()) llmMessages += LlmMessage("system", sys)

            var searchHits: List<WebSearchHit> = emptyList()
            if (_ui.value.webSearch) {
                _ui.value = _ui.value.copy(search = SearchUiState(busy = true, query = prompt))
                when (val r = webSearch.search(prompt, 5)) {
                    is AppResult.Success -> {
                        searchHits = r.data
                        _ui.value = _ui.value.copy(search = SearchUiState(hits = r.data, query = prompt))
                        if (r.data.isNotEmpty()) {
                            llmMessages += LlmMessage(
                                "system",
                                "Web search results for the user's question (cite them when used):\n" +
                                        r.data.take(5).mapIndexed { i, h ->
                                            "[${i + 1}] ${h.title} — ${h.url}\n${h.snippet.take(200)}"
                                        }.joinToString("\n"),
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        _ui.value = _ui.value.copy(
                            search = SearchUiState(),
                            error = "web search failed: ${r.error.debugMessage?.take(80) ?: r.error.kind.name}",
                        )
                    }
                }
            }

            val attachmentsContent = buildAttachmentsContent()
            val history = chatRepo.messages(conv.id).takeLast(24)
            for (m in history) {
                when (m.role) {
                    ChatMessage.Role.USER -> {
                        var content = m.content
                        if (m.id == history.lastOrNull()?.id && attachmentsContent.isNotBlank()) {
                            content += "\n\n$attachmentsContent"
                        }
                        llmMessages += LlmMessage("user", content)
                    }
                    ChatMessage.Role.ASSISTANT -> llmMessages += LlmMessage("assistant", m.content)
                    ChatMessage.Role.SYSTEM -> llmMessages += LlmMessage("system", m.content)
                }
            }

            val sb = StringBuilder()
            streamJob = viewModelScope.launch {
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
                            _ui.value = _ui.value.copy(busy = false, error = describeError(ev.error))
                        }
                        else -> Unit
                    }
                }
                if (sb.isNotEmpty()) {
                    val saved = chatRepo.appendMessage(
                        conv.id, ChatMessage.Role.ASSISTANT, sb.toString(),
                        model = provider.model, sources = searchHits.map { it.url }, mode = MessageMode.CHAT,
                    )
                    _ui.value = _ui.value.copy(busy = false, streamingText = "", attachments = emptyList())
                    appendLocal(saved)
                } else {
                    _ui.value = _ui.value.copy(busy = false)
                }
            }
        }
    }

    private fun sendPlan(prompt: String) {
        viewModelScope.launch {
            val conv = ensureConversation()
            val provider = _ui.value.activeProvider ?: providerRepo.defaultProvider()
            if (provider == null) {
                _ui.value = _ui.value.copy(
                    error = "no AI provider configured — add one in Settings → AI Providers",
                )
                return@launch
            }
            val userMsg = chatRepo.appendMessage(
                conv.id, ChatMessage.Role.USER, prompt, attached = _ui.value.attachments, mode = MessageMode.PLAN,
            )
            appendLocal(userMsg)
            _ui.value = _ui.value.copy(busy = true, streamingText = "", error = null)
            val live = providerRepo.toLiveProvider(provider)

            val llmMessages = mutableListOf<LlmMessage>()
            val sys = buildString {
                append(provider.systemPrompt.ifBlank { "" })
                if (isNotBlank()) append("\n\n")
                append(
                    "You are PocketForge Planner. Produce a numbered, step-by-step execution plan " +
                            "that an autonomous coding agent will follow inside this project. " +
                            "DO NOT modify files. Be concrete: name files, commands and tests. " +
                            "Keep it under 12 steps.",
                )
                projectId?.takeIf { it > 0 }?.let { pid ->
                    projectRepo.getProject(pid)?.let { project ->
                        val scan = projectRepo.scanProject(pid)
                        append("\nActive project: ${project.name} (${project.language})" +
                                (scan?.buildSystem?.let { ", build=$it" } ?: "") + ".")
                    }
                }
            }
            llmMessages += LlmMessage("system", sys)
            for (m in chatRepo.messages(conv.id).takeLast(20)) {
                when (m.role) {
                    ChatMessage.Role.USER -> llmMessages += LlmMessage("user", m.content)
                    ChatMessage.Role.ASSISTANT -> llmMessages += LlmMessage("assistant", m.content)
                    ChatMessage.Role.SYSTEM -> Unit
                }
            }

            val sb = StringBuilder()
            streamJob = viewModelScope.launch {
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
                            _ui.value = _ui.value.copy(busy = false, error = describeError(ev.error))
                        }
                        else -> Unit
                    }
                }
                if (sb.isNotEmpty()) {
                    val saved = chatRepo.appendMessage(
                        conv.id, ChatMessage.Role.ASSISTANT, sb.toString(),
                        model = provider.model, mode = MessageMode.PLAN,
                    )
                    _ui.value = _ui.value.copy(busy = false, streamingText = "", attachments = emptyList())
                    appendLocal(saved)
                } else {
                    _ui.value = _ui.value.copy(busy = false)
                }
            }
        }
    }

    fun approveAgent(remember: Boolean) = engine.approvePending(remember)

    fun denyAgent() = engine.denyPending()

    fun dismissError() {
        _ui.value = _ui.value.copy(error = null)
    }

    private fun describeError(error: AppError): String = when (error.kind) {
        AppError.Kind.UNAUTHORIZED -> "invalid API key (401/403)"
        AppError.Kind.NOT_FOUND -> "endpoint or model not found (404) — check Base URL/model"
        AppError.Kind.RATE_LIMITED -> "rate limited (429)"
        AppError.Kind.NETWORK -> "network error — ${error.debugMessage?.take(120) ?: "check connection"}"
        else -> error.debugMessage ?: error.kind.name
    }
}
