package com.pocketforge.app

import com.google.common.truth.Truth.assertThat
import com.pocketforge.app.core.security.SecretScanner
import org.junit.Test

class SecretScannerTest {

    @Test
    fun `detects openai style key`() {
        val findings = SecretScanner.scanText("const KEY = \"sk-abcdefghij1234567890abcd\"", "config.js")
        assertThat(findings).isNotEmpty()
        assertThat(findings.first().rule).contains("OpenAI")
    }

    @Test
    fun `detects github token`() {
        val findings = SecretScanner.scanText("token=ghp_abcdefghijklmnopqrstuv123456", "ci.yml")
        assertThat(findings).isNotEmpty()
    }

    @Test
    fun `detects generic password assignment`() {
        val findings = SecretScanner.scanText("password = \"supersecret123\"", "settings.properties")
        assertThat(findings).isNotEmpty()
    }

    @Test
    fun `clean code has no findings`() {
        val findings = SecretScanner.scanText(
            """
            fun main() {
                println("hello world")
                val x = 42
            }
            """.trimIndent(),
            "Main.kt",
        )
        assertThat(findings).isEmpty()
    }

    @Test
    fun `findings include line numbers`() {
        val text = "line one\nline two\napiKey: \"sk-abcdefghijklmnop123456\"\nline four"
        val findings = SecretScanner.scanText(text, "a.txt")
        assertThat(findings.first().line).isEqualTo(3)
    }
}
