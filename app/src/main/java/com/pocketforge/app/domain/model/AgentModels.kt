package com.pocketforge.app.domain.model

/** Agent permission levels (spec §26). */
enum class AgentPermission {
    READ, WRITE, DELETE, EXECUTE, NETWORK, GIT, SYSTEM, ROOT;

    companion object {
        /** Default policy per spec: READ auto-allow, WRITE ask, DELETE always ask, EXECUTE ask, ROOT always ask. */
        fun defaults(): Map<AgentPermission, Policy> = mapOf(
            READ to Policy.AUTO_ALLOW,
            WRITE to Policy.ASK,
            DELETE to Policy.ALWAYS_ASK,
            EXECUTE to Policy.ASK,
            NETWORK to Policy.AUTO_ALLOW,
            GIT to Policy.ASK,
            SYSTEM to Policy.ALWAYS_ASK,
            ROOT to Policy.ALWAYS_ASK,
        )
    }

    enum class Policy { AUTO_ALLOW, ASK, ALWAYS_ASK, DENY }
}

/** A single tool the agent can invoke (spec §23). */
data class AgentToolDef(
    val name: String,
    val description: String,
    val permission: AgentPermission,
    val parametersSchema: String,
)

sealed interface ToolResult {
    data class Ok(val output: String) : ToolResult
    data class Err(val message: String) : ToolResult
}

/** Live agent activity entries (spec §28). */
data class AgentActivityItem(
    val id: Long,
    val sessionId: Long,
    val toolName: String?,
    val title: String,
    val detail: String,
    val state: State,
    val at: Long,
) {
    enum class State { RUNNING, DONE, FAILED, AWAITING_PERMISSION, CANCELLED }
}

data class AgentSessionInfo(
    val id: Long,
    val projectId: Long?,
    val goal: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val state: State,
) {
    enum class State { RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }
}

/** A permission request surfaced to the user. */
data class PermissionRequest(
    val id: Long,
    val toolName: String,
    val permission: AgentPermission,
    val summary: String,
    val detail: String,
    val dangerous: Boolean,
)

/** A proposed file edit (patch) the user can accept/reject (spec §24). */
data class AgentPatch(
    val filePath: String,
    val before: String,
    val after: String,
    val summary: String,
)
