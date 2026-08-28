package com.pocketforge.app

import com.pocketforge.app.ai.agent.JsonToolProtocol
import com.pocketforge.app.domain.model.MessageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for the universal JSON tool protocol (v1.2.0 Agent, spec §3):
 * models without native function calling (Gemini/Claude/GLM/local) emit fenced
 * JSON tool calls that the engine must parse reliably.
 */
class JsonToolProtocolTest {

    @Test
    fun `parses fenced json tool call`() {
        val text = """
            Let me check the project first.
            ```json
            {"tool": "list_files", "args": {}}
            ```
        """.trimIndent()
        val call = JsonToolProtocol.parse(text)
        assertEquals("list_files", call?.tool)
        assertEquals(emptyMap<String, String>(), call?.args)
    }

    @Test
    fun `parses tool call with nested args`() {
        val text = """
            ```json
            {"tool": "write_file", "args": {"path": "src/Main.kt", "content": "fun main() {}"}}
            ```
        """.trimIndent()
        val call = JsonToolProtocol.parse(text)
        assertEquals("write_file", call?.tool)
        assertEquals("src/Main.kt", call?.args?.get("path"))
        assertEquals("fun main() {}", call?.args?.get("content"))
    }

    @Test
    fun `parses bare object without args key by using root fields`() {
        val text = """{"tool": "read_file", "path": "README.md"}"""
        val call = JsonToolProtocol.parse(text)
        assertEquals("read_file", call?.tool)
        assertEquals("README.md", call?.args?.get("path"))
    }

    @Test
    fun `uses the last tool call when multiple present`() {
        val text = """
            ```json
            {"tool": "list_files", "args": {}}
            ```
            ok
            ```json
            {"tool": "read_file", "args": {"path": "a.txt"}}
            ```
        """.trimIndent()
        val call = JsonToolProtocol.parse(text)
        assertEquals("read_file", call?.tool)
    }

    @Test
    fun `returns null for plain text without tool calls`() {
        assertNull(JsonToolProtocol.parse("Here is my final answer with no tools."))
        assertNull(JsonToolProtocol.parse(""))
        assertNull(JsonToolProtocol.parse("```json\n{\"name\": \"x\"}\n```"))
    }
}

/** MessageMode normalization guards the unified workspace (spec §2). */
class MessageModeTest {
    @Test
    fun `normalizes known and unknown modes`() {
        assertEquals("chat", MessageMode.normalized(null))
        assertEquals("chat", MessageMode.normalized("CHAT"))
        assertEquals("agent", MessageMode.normalized("agent"))
        assertEquals("plan", MessageMode.normalized("Plan"))
        assertEquals("chat", MessageMode.normalized("bogus"))
    }
}
