package com.pocketforge.app.core.security

/**
 * Scans file trees / outgoing archives for accidental secrets (spec §63).
 * Runs before: Git push, Source ZIP creation and Upload.
 * On detection the operation is BLOCKED until the user explicitly confirms.
 */
object SecretScanner {

    data class Finding(val file: String, val line: Int, val rule: String, val preview: String)

    private val RULES: List<Pair<String, Regex>> = listOf(
        "OpenAI-style key" to Regex("""sk-[A-Za-z0-9_-]{16,}"""),
        "GitHub token" to Regex("""gh[pousr]_[A-Za-z0-9]{20,}"""),
        "AWS access key" to Regex("""AKIA[0-9A-Z]{16}"""),
        "Google API key" to Regex("""AIza[0-9A-Za-z_-]{30,}"""),
        "Slack token" to Regex("""xox[abprs]-[A-Za-z0-9-]{10,}"""),
        "Private key block" to Regex("""-----BEGIN (?:RSA |EC |OPENSSH |PGP )?PRIVATE KEY-----"""),
        "JWT" to Regex("""eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}"""),
        "Generic secret assignment" to Regex("""(?i)(api[_-]?key|secret|password|passwd|token)\s*[=:]\s*['"][^'"\s]{8,}['"]"""),
        "Bearer token" to Regex("""Bearer\s+[A-Za-z0-9_\-=.]{24,}"""),
        "Telegram bot token" to Regex("""[0-9]{8,10}:[A-Za-z0-9_-]{30,}"""),
    )

    /** Excluded from scanning — build artifacts and VCS internals. */
    private val SKIP_DIRS = setOf(".git", "build", ".gradle", ".idea", "node_modules", ".cxx")

    /** Scans [text]; returns findings for a single file. */
    fun scanText(text: String, fileName: String): List<Finding> {
        val findings = mutableListOf<Finding>()
        text.lines().forEachIndexed { idx, line ->
            for ((rule, regex) in RULES) {
                regex.find(line)?.let { m ->
                    findings += Finding(fileName, idx + 1, rule, m.value.take(24) + "…")
                }
            }
        }
        return findings
    }

    /** Recursively scans [root]. Blocking findings = potential secrets. */
    fun scanTree(root: java.io.File, maxFileBytes: Long = 1 shl 20): List<Finding> {
        val findings = mutableListOf<Finding>()
        root.walkTopDown()
            .onEnter { dir -> dir.name !in SKIP_DIRS }
            .filter { it.isFile && it.length() in 1..maxFileBytes }
            .forEach { file ->
                runCatching {
                    val text = file.readText()
                    findings += scanText(text, relName(root, file))
                }
            }
        return findings
    }

    private fun relName(root: java.io.File, file: java.io.File): String =
        com.pocketforge.app.core.common.PathUtils.relativeTo(root, file) ?: file.name
}
