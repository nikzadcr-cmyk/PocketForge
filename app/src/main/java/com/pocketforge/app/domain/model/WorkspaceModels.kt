package com.pocketforge.app.domain.model

/** Terminal session metadata (spec §14). Live streams are in-memory. */
data class TerminalSessionInfo(
    val id: String,
    val title: String,
    val workingDir: String,
    val createdAt: Long,
    val lastUsedAt: Long,
)

data class TerminalLine(
    val text: String,
    val stream: Stream,
    val at: Long = System.currentTimeMillis(),
) {
    enum class Stream { STDIN, STDOUT, STDERR, SYSTEM }

    /** Terminal content is always rendered LTR (spec §4). */
    val isLtr: Boolean get() = true
}

/** Git status entry (spec §31). */
data class GitStatusEntry(val path: String, val state: State) {
    enum class State { MODIFIED, ADDED, DELETED, UNTRACKED, RENAMED, CONFLICT }
}

data class GitCommitInfo(val id: String, val shortId: String, val author: String, val message: String, val time: Long)

data class GitDiffResult(val files: List<FileDiff>) {
    data class FileDiff(val path: String, val changeType: String, val patch: String)
}

/** Problems panel item (spec §56). */
data class Problem(
    val file: String,
    val line: Int,
    val column: Int,
    val message: String,
    val severity: Severity,
) {
    enum class Severity { ERROR, WARNING, INFO }
}

/** Web search result (spec §30). */
data class WebSearchHit(val title: String, val url: String, val snippet: String)

/** App notification center entry (spec §57). */
data class AppNotification(
    val id: Long,
    val title: String,
    val body: String,
    val at: Long,
    val read: Boolean,
    val kind: Kind,
) {
    enum class Kind { BUILD, AGENT, GIT, UPLOAD, ERROR, INFO }
}
