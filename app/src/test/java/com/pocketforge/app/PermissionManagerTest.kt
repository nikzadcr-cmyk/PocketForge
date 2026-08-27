package com.pocketforge.app

import com.google.common.truth.Truth.assertThat
import com.pocketforge.app.ai.agent.PermissionManager
import com.pocketforge.app.domain.model.AgentPermission
import org.junit.Test

class PermissionManagerTest {

    @Test
    fun `read is auto-allowed by default`() {
        val pm = PermissionManager()
        val d = pm.evaluate("read_file", AgentPermission.READ, "k1", "read x", dangerous = false)
        assertThat(d.allowed).isTrue()
        assertThat(d.needsUserApproval).isFalse()
    }

    @Test
    fun `write requires approval first time then remembered`() {
        val pm = PermissionManager()
        val d1 = pm.evaluate("write_file", AgentPermission.WRITE, "k2", "write x", dangerous = false)
        assertThat(d1.needsUserApproval).isTrue()
        pm.approve("k2", remember = true)
        val d2 = pm.evaluate("write_file", AgentPermission.WRITE, "k2", "write x", dangerous = false)
        assertThat(d2.allowed).isTrue()
    }

    @Test
    fun `dangerous always asks even for execute policy`() {
        val pm = PermissionManager()
        val d = pm.evaluate("run_command", AgentPermission.EXECUTE, "k3", "rm -rf /", dangerous = true)
        assertThat(d.allowed).isFalse()
        assertThat(d.needsUserApproval).isTrue()
        assertThat(d.dangerous).isTrue()
    }

    @Test
    fun `deny policy blocks without approval`() {
        val pm = PermissionManager()
        pm.setPolicy(AgentPermission.NETWORK, AgentPermission.Policy.DENY)
        val d = pm.evaluate("web_search", AgentPermission.NETWORK, "k4", "search", dangerous = false)
        assertThat(d.allowed).isFalse()
        assertThat(d.needsUserApproval).isFalse()
    }

    @Test
    fun `reset restores defaults`() {
        val pm = PermissionManager()
        pm.setPolicy(AgentPermission.READ, AgentPermission.Policy.DENY)
        pm.resetPolicies()
        val d = pm.evaluate("read_file", AgentPermission.READ, "k5", "read", dangerous = false)
        assertThat(d.allowed).isTrue()
    }
}
