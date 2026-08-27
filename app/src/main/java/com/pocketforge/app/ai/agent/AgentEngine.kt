package com.pocketforge.app.ai.agent

import com.pocketforge.app.ai.provider.OpenAiCompatibleProvider
import com.pocketforge.app.ai.tools.AgentTools
import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.core.security.SecretScanner
import com.pocketforge.app.data.fs.WorkspaceManager
import com.pocketforge.app.data.git.GitManager
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.model.AgentActivityItem
import com.pocketforge.app.domain.model.AgentPermission
import com.pocketforge.app.domain.model.AgentSessionInfo
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.LlmToolSpec
import com.pocketforge.app.domain.model.PermissionRequest
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.model.ToolResult
import com.pocketforge.app.domain.repo.AgentRepository
import com.pocketforge.app.domain.repo.NotificationRepository
import com.pocketforge.app.terminal.CommandRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Tool-based Agent orchestrator (spec §22):
 *   User goal -> AgentEngine loop -> LLM (function calling) -> PermissionManager -> Tools -> result -> LLM -> ...
 *
 * The engine records a live activity trail, persists sessions, supports
 * cancellation and can run inside a foreground service (background agent).
 */
@Singleton
class AgentEngine @Inject constructor(
    private val agentRepo: AgentRepository,
    private val providerRepo: ProviderRepositoryImpl,
    private val workspace: WorkspaceManager,
    private val git: GitManager,
    private val commandRunner: CommandRunner,
    private val webSearch: com.pocketforge.app.data.search.WebSearchEngine,
    private val notifications: NotificationRepository,
    private val permissions: PermissionManager,
) {
    private val scope = CoroutineScope(SupervisorJob())
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class RunningState(
        val sessionId: Long,
        val goal: String,
        val projectName: String?,
        val step: Int = 0,
        val finished: Boolean = false,
    )

    private val _running = MutableStateFlow<RunningState?>(null)
    val running: StateFlow<RunningState?> = _running

    private val _pendingPermission = MutableStateFlow<PermissionRequest?>(null)
    val pendingPermission: StateFlow<PermissionRequest?> = _pendingPermission

    private val _liveActivity = MutableStateFlow<List<AgentActivityItem>>(emptyList())
    val liveActivity: StateFlow<List<AgentActivityItem>> = _liveActivity

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events

    private val jobs = ConcurrentHashMap<Long, Job>()
    private val permissionGates = ConcurrentHashMap<Long, PermissionGate>()

    inner class PermissionGate {
        @Volatile var response: Pair<Boolean, Boolean>? = null // allowed, remember

        suspend fun await(): Pair<Boolean, Boolean> = suspendCancellableCoroutine { cont ->
            scope.launch {
                while (response == null) kotlinx.coroutines.delay(120)
                cont.resume(response!!)
            }
        }

        fun answer(allowed: Boolean, remember: Boolean) { response = allowed to remember }
    }

    fun isRunning(): Boolean = _running.value != null

    fun start(project: Project?, goal: String, provider: com.pocketforge.app.domain.model.AiProviderConfig) {
        if (isRunning()) return
        scope.launch {
            val session = agentRepo.startSession(project?.id, goal)
            val tools = AgentTools(project ?: ghostProject(), workspace, git, commandRunner, webSearch)
            val activity = mutableListOf<AgentActivityItem>()
            _liveActivity.value = emptyList()

            fun log(toolName: String?, title: String, detail: String, state: AgentActivityItem.State) {
                val item = AgentActivityItem(
                    id = activity.size + 1L, sessionId = session.id, toolName = toolName,
                    title = title, detail = detail, state = state, at = System.currentTimeMillis(),
                )
                activity += item
                _liveActivity.value = activity.toList()
                scope.launch {
                    agentRepo.logActivity(session.id, toolName, title, detail, state)
                }
            }

            _running.value = RunningState(session.id, goal, project?.name)
            val job = scope.launch {
                try {
                    runLoop(session.id, project, goal, provider, tools, ::log)
                } catch (e: CancellationException) {
                    log(null, "Cancelled", "Agent stopped by user", AgentActivityItem.State.CANCELLED)
                    agentRepo.finishSession(session.id, AgentSessionInfo.State.CANCELLED)
                } catch (e: Exception) {
                    log(null, "Failed", e.message ?: "unknown error", AgentActivityItem.State.FAILED)
                    agentRepo.finishSession(session.id, AgentSessionInfo.State.FAILED)
                } finally {
                    _running.value = null
                    _pendingPermission.value = null
                    permissions.clearSessionApprovals()
                    _events.tryEmit("finished")
                }
            }
            jobs[session.id] = job
        }
    }

    private fun ghostProject(): Project = Project(
        id = -1, name = "scratchpad",
        path = workspace.root.resolve("scratchpad").apply { mkdirs() }.absolutePath,
        language = "Scratch", createdAt = 0, updatedAt = 0,
    )

    private suspend fun runLoop(
        sessionId: Long,
        project: Project?,
        goal: String,
        providerConfig: com.pocketforge.app.domain.model.AiProviderConfig,
        tools: AgentTools,
        log: (String?, String, String, AgentActivityItem.State) -> Unit,
    ) {
        val live = providerRepo.toLiveProvider(providerConfig) as OpenAiCompatibleProvider
        val systemPrompt = buildSystemPrompt(project, tools)

        val messages = mutableListOf(
            LlmMessage("system", systemPrompt),
            LlmMessage("user", goal),
        )

        log(null, "Agent started", "goal: $goal", AgentActivityItem.State.DONE)

        var step = 0
        val maxSteps = 24
        while (step < maxSteps) {
            step++
            _running.value = _running.value?.copy(step = step)
            log(null, "Thinking…", "step $step/$maxSteps", AgentActivityItem.State.RUNNING)

            val toolCallEvents = mutableListOf<AiStreamEvent.ToolCall>()
            var assistantText = StringBuilder()
            var failed: AppError? = null

            val stream = live.stream(
                messages = messages,
                tools = tools.defs().map { LlmToolSpec(it.name, it.description, it.parametersSchema) },
                temperature = providerConfig.temperature,
                topP = providerConfig.topP,
                maxTokens = providerConfig.maxTokens,
            )
            stream.collect { ev ->
                when (ev) {
                    is AiStreamEvent.Delta -> assistantText.append(ev.text)
                    is AiStreamEvent.ToolCall -> toolCallEvents += ev
                    is AiStreamEvent.Completed -> Unit
                    is AiStreamEvent.Failed -> failed = ev.error
                }
            }

            failed?.let { err ->
                log(null, "AI error", "${err.kind.name}: ${err.debugMessage.orEmpty().take(160)}", AgentActivityItem.State.FAILED)
                agentRepo.finishSession(sessionId, AgentSessionInfo.State.FAILED)
                return
            }

            val toolCalls = OpenAiCompatibleProvider.mergeToolCalls(toolCallEvents)

            if (toolCalls.isEmpty()) {
                val finalText = assistantText.toString().ifBlank { "(no output)" }
                messages += LlmMessage("assistant", finalText)
                log(null, "Agent finished", finalText.take(200), AgentActivityItem.State.DONE)
                agentRepo.finishSession(sessionId, AgentSessionInfo.State.COMPLETED)
                notifications.add("Agent finished", finalText.take(120), com.pocketforge.app.domain.model.AppNotification.Kind.AGENT)
                return
            }

            // feed assistant tool_call turn back
            messages += LlmMessage(
                role = "assistant",
                content = assistantText.toString().ifBlank { null },
                toolCalls = toolCalls.map { com.pocketforge.app.domain.model.LlmToolCall(it.id, it.name, it.arguments) },
            )

            for (call in toolCalls) {
                val args: Map<String, String> = parseArgs(call.arguments)
                val permission = tools.permissionOf(call.name) ?: AgentPermission.SYSTEM
                val summary = describeAction(call.name, args)
                val dangerous = permission == AgentPermission.EXECUTE &&
                        PermissionManager.classifyCommand(commandRunner, args["command"] ?: "") ||
                        permission == AgentPermission.DELETE ||
                        permission == AgentPermission.ROOT ||
                        permission == AgentPermission.SYSTEM

                val key = PermissionManager.actionKey(call.name, call.arguments)
                val decision = permissions.evaluate(call.name, permission, key, summary, dangerous)
                var allowed = decision.allowed

                if (decision.needsUserApproval) {
                    log(call.name, "Needs approval", summary, AgentActivityItem.State.AWAITING_PERMISSION)
                    val gate = PermissionGate()
                    permissionGates[sessionId] = gate
                    _pendingPermission.value = PermissionRequest(
                        id = sessionId, toolName = call.name, permission = permission,
                        summary = summary, detail = args.toString(), dangerous = dangerous,
                    )
                    val (granted, remember) = gate.await()
                    permissionGates.remove(sessionId)
                    _pendingPermission.value = null
                    if (granted) {
                        permissions.approve(key, remember)
                        allowed = true
                    } else {
                        allowed = false
                    }
                }

                if (!allowed && decision.needsUserApproval) {
                    messages += LlmMessage("tool", "Permission denied by user for: ${call.name}", toolCallId = call.id, name = call.name)
                    log(call.name, "Denied", summary, AgentActivityItem.State.FAILED)
                    continue
                }
                if (!allowed && !decision.needsUserApproval) {
                    messages += LlmMessage("tool", "Blocked by permission policy: ${decision.reason}", toolCallId = call.id, name = call.name)
                    log(call.name, "Blocked", decision.reason, AgentActivityItem.State.FAILED)
                    continue
                }

                log(call.name, "Running", summary, AgentActivityItem.State.RUNNING)
                val handler = tools.get(call.name)
                val result: ToolResult = if (handler == null) {
                    ToolResult.Err("Unknown tool: ${call.name}")
                } else {
                    try {
                        handler(args)
                    } catch (e: Exception) {
                        ToolResult.Err(e.message ?: "tool crashed")
                    }
                }

                val output = when (result) {
                    is ToolResult.Ok -> result.output
                    is ToolResult.Err -> "ERROR: ${result.message}"
                }
                messages += LlmMessage("tool", output.take(12_000), toolCallId = call.id, name = call.name)
                log(
                    call.name, if (result is ToolResult.Ok) "Done" else "Failed",
                    output.take(240),
                    if (result is ToolResult.Ok) AgentActivityItem.State.DONE else AgentActivityItem.State.FAILED,
                )
            }
        }
        log(null, "Stopped", "reached max steps ($maxSteps)", AgentActivityItem.State.DONE)
        agentRepo.finishSession(sessionId, AgentSessionInfo.State.COMPLETED)
    }

    private fun parseArgs(raw: String): Map<String, String> {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyMap()
        return obj.entries.associate { (k, v) -> k to runCatching { v.jsonPrimitive.content }.getOrDefault(v.toString()) }
    }

    private fun describeAction(toolName: String, args: Map<String, String>): String = when (toolName) {
        "run_command" -> "${args["command"].orEmpty()}".take(120)
        "write_file", "edit_file", "read_file", "delete_file" -> "${toolName}: ${args["path"].orEmpty()}"
        "web_search" -> "web_search: ${args["query"].orEmpty()}"
        else -> "$toolName ${args.entries.take(2).joinToString { "${it.key}=${it.value.take(40)}" }}"
    }

    fun approvePending(remember: Boolean) {
        val session = _running.value ?: return
        permissionGates[session.sessionId]?.answer(true, remember)
    }

    fun denyPending() {
        val session = _running.value ?: return
        permissionGates[session.sessionId]?.answer(false, false)
    }

    fun stop() {
        val session = _running.value ?: return
        jobs[session.sessionId]?.cancel()
    }

    private fun buildSystemPrompt(project: Project?, tools: AgentTools): String {
        val scan = project?.let { workspace.analyze(it) }
        return buildString {
            appendLine("You are PocketForge Agent, an autonomous coding agent running on an Android device.")
            appendLine("You accomplish goals by CALLING TOOLS. Prefer edit_file for precise changes; read before writing.")
            appendLine("Run shell commands only when needed; the device sandbox has no root access.")
            appendLine("Always explain briefly between tool calls. Final answer: summarize what you did.")
            appendLine()
            if (project != null) {
                appendLine("Project: ${project.name} (${project.language})")
                if (scan != null) {
                    appendLine("Detected: language=${scan.language}, framework=${scan.frameworkHint ?: "n/a"}, build=${scan.buildSystem ?: "n/a"}")
                }
            } else {
                appendLine("No project is open — use absolute-free relative paths in the scratchpad workspace.")
            }
            appendLine()
            appendLine("Security: user approval is required for delete/run/root/dangerous actions. Never attempt to bypass.")
        }
    }

    /** Pre-flight secret scan before source export/push initiated by agent (spec §63). */
    fun scanForSecrets(project: Project): List<SecretScanner.Finding> =
        SecretScanner.scanTree(workspace.projectDir(project))
}
