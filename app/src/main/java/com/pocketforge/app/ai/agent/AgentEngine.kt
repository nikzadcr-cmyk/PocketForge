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
import com.pocketforge.app.domain.model.AiProviderConfig
import com.pocketforge.app.domain.model.AiStreamEvent
import com.pocketforge.app.domain.model.AppNotification
import com.pocketforge.app.domain.model.LlmMessage
import com.pocketforge.app.domain.model.LlmToolCall
import com.pocketforge.app.domain.model.LlmToolSpec
import com.pocketforge.app.domain.model.PermissionRequest
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.model.ProviderKind
import com.pocketforge.app.domain.model.ToolResult
import com.pocketforge.app.domain.repo.AgentRepository
import com.pocketforge.app.domain.repo.NotificationRepository
import com.pocketforge.app.terminal.CommandRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Emitted when an agent run reaches a terminal state. */
data class AgentFinishedEvent(
    val sessionId: Long,
    val conversationId: Long?,
    val state: AgentSessionInfo.State,
    val finalText: String,
)

/**
 * Tool-based Agent orchestrator (spec §22, v1.2.0 unified workspace):
 *   User goal -> AgentEngine loop -> LLM -> PermissionManager -> Tools -> result -> LLM -> ...
 *
 * Tool-protocol support is provider-aware:
 *  - OpenAI-compatible providers: native function calling (tools parameter).
 *  - Gemini / Claude / GLM / local models: universal JSON tool protocol — the model
 *    emits fenced {"tool": ..., "args": {...}} blocks that the engine parses and
 *    executes, feeding results back until the final answer.
 *
 * The engine records a live activity trail, supports cancellation, optional
 * conversation linkage (one AI Workspace) and runs headless from any screen.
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
        val conversationId: Long?,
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

    private val _events = MutableSharedFlow<AgentFinishedEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<AgentFinishedEvent> = _events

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

    fun start(
        project: Project?,
        goal: String,
        provider: AiProviderConfig,
        conversationId: Long? = null,
    ) {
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

            _running.value = RunningState(session.id, conversationId, goal, project?.name)
            val job = scope.launch {
                var finished = AgentSessionInfo.State.COMPLETED
                var finalText = ""
                try {
                    val (state, text) = runLoop(session.id, project, goal, provider, tools, ::log)
                    finished = state
                    finalText = text
                } catch (e: CancellationException) {
                    log(null, "Cancelled", "Agent stopped by user", AgentActivityItem.State.CANCELLED)
                    agentRepo.finishSession(session.id, AgentSessionInfo.State.CANCELLED)
                    finished = AgentSessionInfo.State.CANCELLED
                    finalText = "_Agent stopped by user._"
                } catch (e: Exception) {
                    log(null, "Failed", e.message ?: "unknown error", AgentActivityItem.State.FAILED)
                    agentRepo.finishSession(session.id, AgentSessionInfo.State.FAILED)
                    finished = AgentSessionInfo.State.FAILED
                    finalText = "_Agent failed: ${e.message ?: "unknown error"}_"
                } finally {
                    _running.value = null
                    _pendingPermission.value = null
                    permissions.clearSessionApprovals()
                    if (finalText.isBlank()) finalText = when (finished) {
                        AgentSessionInfo.State.COMPLETED -> "_Agent finished._"
                        else -> "_Agent ${finished.name.lowercase()}._"
                    }
                    _events.tryEmit(
                        AgentFinishedEvent(session.id, conversationId, finished, finalText)
                    )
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

    /** Runs the tool loop; returns the terminal state and final assistant text. */
    private suspend fun runLoop(
        sessionId: Long,
        project: Project?,
        goal: String,
        providerConfig: AiProviderConfig,
        tools: AgentTools,
        log: (String?, String, String, AgentActivityItem.State) -> Unit,
    ): Pair<AgentSessionInfo.State, String> {
        val live = providerRepo.toLiveProvider(providerConfig)
        val useNativeTools = ProviderKind.supportsNativeTools(providerConfig.kind) &&
                live is OpenAiCompatibleProvider
        val systemPrompt = buildSystemPrompt(project, tools, useNativeTools)

        val messages = mutableListOf(
            LlmMessage("system", systemPrompt),
            LlmMessage("user", goal),
        )

        log(null, "Agent started", goal.take(160), AgentActivityItem.State.DONE)

        var lastAssistantText = ""
        var step = 0
        val maxSteps = 24
        while (step < maxSteps) {
            step++
            _running.value = _running.value?.copy(step = step)
            log(null, "Thinking…", "step $step/$maxSteps", AgentActivityItem.State.RUNNING)

            val toolCallEvents = mutableListOf<AiStreamEvent.ToolCall>()
            val assistantText = StringBuilder()
            var failed: AppError? = null

            val stream = live.stream(
                messages = messages,
                tools = if (useNativeTools) tools.defs().map { LlmToolSpec(it.name, it.description, it.parametersSchema) } else emptyList(),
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
                return AgentSessionInfo.State.FAILED to
                        "_AI request failed: ${err.debugMessage ?: err.kind.name}_"
            }

            val text = assistantText.toString()
            if (text.isNotBlank()) lastAssistantText = text

            // ---- resolve tool calls for this turn -------------------------------
            val nativeCalls: List<LlmToolCall> = if (useNativeTools) {
                OpenAiCompatibleProvider.mergeToolCalls(toolCallEvents)
            } else {
                emptyList()
            }
            val jsonCall: JsonToolCall? = if (!useNativeTools) parseJsonToolCall(text) else null

            if (nativeCalls.isEmpty() && jsonCall == null) {
                val finalText = text.ifBlank { lastAssistantText.ifBlank { "(no output)" } }
                log(null, "Agent finished", finalText.take(200), AgentActivityItem.State.DONE)
                agentRepo.finishSession(sessionId, AgentSessionInfo.State.COMPLETED)
                notifications.add(
                    "Agent finished", finalText.take(120), AppNotification.Kind.AGENT
                )
                return AgentSessionInfo.State.COMPLETED to finalText
            }

            // ---- execute each tool call under the permission policy -------------
            data class Executed(val id: String, val name: String, val output: String)

            val executed = mutableListOf<Executed>()

            if (useNativeTools) {
                messages += LlmMessage(
                    role = "assistant",
                    content = text.ifBlank { null },
                    toolCalls = nativeCalls,
                )
                for (call in nativeCalls) {
                    val args = parseArgs(call.arguments)
                    val outcome = executeTool(call.name, args, tools, sessionId, log, call.id, call.arguments)
                    executed += Executed(call.id, call.name, outcome.first)
                    if (outcome.second != null) messages += outcome.second!!
                }
            } else {
                val call = jsonCall!!
                val args = call.args
                messages += LlmMessage("assistant", text)
                val outcome = executeTool(call.tool, args, tools, sessionId, log)
                executed += Executed("json", call.tool, outcome.first)
                // Universal models only guarantee user/assistant roles — feed results back as user.
                messages += LlmMessage(
                    "user",
                    "TOOL RESULT (${call.tool}):\n${outcome.first.take(10_000)}\n\n" +
                            "Continue: call the next tool, or write the final answer WITHOUT a tool block.",
                )
            }
        }
        val stopText = (lastAssistantText.ifBlank { "Reached the maximum number of agent steps." })
        log(null, "Stopped", "reached max steps ($maxSteps)", AgentActivityItem.State.DONE)
        agentRepo.finishSession(sessionId, AgentSessionInfo.State.COMPLETED)
        return AgentSessionInfo.State.COMPLETED to stopText
    }

    /** Executes one tool under permissions; returns output + optional OpenAI-format tool message. */
    private suspend fun executeTool(
        toolName: String,
        args: Map<String, String>,
        tools: AgentTools,
        sessionId: Long,
        log: (String?, String, String, AgentActivityItem.State) -> Unit,
        toolCallId: String? = null,
        rawArgs: String = "",
    ): Pair<String, LlmMessage?> {
        val permission = tools.permissionOf(toolName) ?: AgentPermission.SYSTEM
        val summary = describeAction(toolName, args)
        val dangerous = permission == AgentPermission.EXECUTE &&
                PermissionManager.classifyCommand(commandRunner, args["command"] ?: "") ||
                permission == AgentPermission.DELETE ||
                permission == AgentPermission.ROOT ||
                permission == AgentPermission.SYSTEM

        val key = PermissionManager.actionKey(toolName, rawArgs.ifBlank { argsJson(args) })
        val decision = permissions.evaluate(toolName, permission, key, summary, dangerous)
        var allowed = decision.allowed

        if (decision.needsUserApproval) {
            log(toolName, "Needs approval", summary, AgentActivityItem.State.AWAITING_PERMISSION)
            val gate = PermissionGate()
            permissionGates[sessionId] = gate
            _pendingPermission.value = PermissionRequest(
                id = sessionId, toolName = toolName, permission = permission,
                summary = summary, detail = args.toString(), dangerous = dangerous,
            )
            val (granted, remember) = gate.await()
            permissionGates.remove(sessionId)
            _pendingPermission.value = null
            allowed = if (granted) {
                permissions.approve(key, remember)
                true
            } else {
                false
            }
        }

        if (!allowed) {
            val reason = if (decision.needsUserApproval) "Permission denied by user" else "Blocked by policy: ${decision.reason}"
            log(toolName, if (decision.needsUserApproval) "Denied" else "Blocked", summary, AgentActivityItem.State.FAILED)
            val out = "ERROR: $reason for: $toolName"
            return out to LlmMessage("tool", out, toolCallId = toolCallId, name = toolName)
        }

        log(toolName, "Running", summary, AgentActivityItem.State.RUNNING)
        val handler = tools.get(toolName)
        val result: ToolResult = if (handler == null) {
            ToolResult.Err("Unknown tool: $toolName")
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
        log(
            toolName, if (result is ToolResult.Ok) "Done" else "Failed",
            output.take(240),
            if (result is ToolResult.Ok) AgentActivityItem.State.DONE else AgentActivityItem.State.FAILED,
        )
        return output to LlmMessage("tool", output.take(12_000), toolCallId = toolCallId, name = toolName)
    }

    // ---------- JSON tool protocol (Gemini / Claude / GLM / local models) ----------

    data class JsonToolCall(val tool: String, val args: Map<String, String>)

    private fun parseJsonToolCall(text: String): JsonToolCall? =
        JsonToolProtocol.parse(text)?.let { JsonToolCall(it.tool, it.args) }

    private fun argsJson(args: Map<String, String>): String =
        runCatching { json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), kotlinx.serialization.json.buildJsonObject {
            args.forEach { (k, v) -> put(k, kotlinx.serialization.json.JsonPrimitive(v)) }
        }) }.getOrDefault(args.toString())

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

    private fun buildSystemPrompt(project: Project?, tools: AgentTools, nativeTools: Boolean): String {
        val scan = project?.let { workspace.analyze(it) }
        return buildString {
            appendLine("You are PocketForge Agent, an autonomous coding agent running on an Android device.")
            appendLine("You accomplish goals by CALLING TOOLS. Prefer edit_file for precise changes; read before writing.")
            appendLine("Run shell commands only when needed; the device sandbox has no root access.")
            appendLine("Always explain briefly between tool calls. Final answer: summarize what you did.")
            appendLine()
            if (!nativeTools) {
                appendLine("## Tool protocol (MANDATORY)")
                appendLine("To call a tool, output a fenced JSON block and nothing else inside it:")
                appendLine("```json")
                appendLine("""{"tool": "tool_name", "args": {"param": "value"}}""")
                appendLine("```")
                appendLine("You will receive a message starting with TOOL RESULT. Continue from there.")
                appendLine("When the goal is fully achieved, write your final summary with NO tool block.")
                appendLine("Available tools:")
                for (d in tools.defs()) appendLine("- ${d.name}: ${d.description}")
                appendLine()
            }
            if (project != null) {
                appendLine("Project: ${project.name} (${project.language})")
                if (scan != null) {
                    appendLine("Detected: language=${scan.language}, framework=${scan.frameworkHint ?: "n/a"}, build=${scan.buildSystem ?: "n/a"}")
                }
            } else {
                appendLine("No project is open — use relative paths in the scratchpad workspace.")
            }
            appendLine()
            appendLine("Security: user approval is required for delete/run/root/dangerous actions. Never attempt to bypass.")
        }
    }

    /** Pre-flight secret scan before source export/push initiated by agent (spec §63). */
    fun scanForSecrets(project: Project): List<SecretScanner.Finding> =
        SecretScanner.scanTree(workspace.projectDir(project))
}
