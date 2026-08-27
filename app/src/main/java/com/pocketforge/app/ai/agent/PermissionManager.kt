package com.pocketforge.app.ai.agent

import com.pocketforge.app.domain.model.AgentPermission
import com.pocketforge.app.terminal.CommandRunner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Agent permission gate (spec §26–27).
 *  READ / NETWORK  -> auto-allow (configurable)
 *  WRITE / EXECUTE / GIT -> ask (session memory: same command may be remembered)
 *  DELETE / SYSTEM / ROOT + dangerous shell patterns -> ALWAYS ask
 */
@Singleton
class PermissionManager @Inject constructor() {

    data class Decision(
        val allowed: Boolean,
        val needsUserApproval: Boolean,
        val reason: String,
        val dangerous: Boolean = false,
    )

    /** permission -> policy, mutable from Settings. */
    private val policies = MutableStateFlow(AgentPermission.defaults())
    val currentPolicies: StateFlow<Map<AgentPermission, AgentPermission.Policy>> = policies

    /** session-scoped "don't ask again for this exact action" memory. */
    private val approvedActions = ConcurrentHashMap.newKeySet<String>()

    fun setPolicy(permission: AgentPermission, policy: AgentPermission.Policy) {
        policies.value = policies.value + (permission to policy)
    }

    fun resetPolicies() {
        policies.value = AgentPermission.defaults()
    }

    fun evaluate(
        toolName: String,
        permission: AgentPermission,
        actionKey: String,
        summary: String,
        dangerous: Boolean,
    ): Decision {
        if (dangerous) {
            return if (approvedActions.contains(actionKey)) Decision(true, false, "pre-approved")
            else Decision(false, true, "dangerous — explicit approval required", dangerous = true)
        }
        return when (policies.value[permission] ?: AgentPermission.Policy.ASK) {
            AgentPermission.Policy.AUTO_ALLOW -> Decision(true, false, "policy: auto-allow $permission")
            AgentPermission.Policy.DENY -> Decision(false, false, "policy: denied $permission")
            AgentPermission.Policy.ALWAYS_ASK ->
                if (approvedActions.contains(actionKey)) Decision(true, false, "pre-approved")
                else Decision(false, true, "policy: always ask $permission")
            AgentPermission.Policy.ASK ->
                if (approvedActions.contains(actionKey)) Decision(true, false, "pre-approved")
                else Decision(false, true, "policy: ask $permission")
        }
    }

    fun approve(actionKey: String, remember: Boolean) {
        if (remember) approvedActions.add(actionKey)
    }

    fun deny() { /* nothing to remember */ }

    fun clearSessionApprovals() = approvedActions.clear()

    companion object {
        fun classifyCommand(runner: CommandRunner, command: String): Boolean = runner.isDangerous(command)

        fun actionKey(toolName: String, argsJson: String): String = "$toolName:${argsJson.hashCode()}"
    }
}
