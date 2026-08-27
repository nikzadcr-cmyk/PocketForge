package com.pocketforge.app.domain.model

/** Core project model (spec §10). */
data class Project(
    val id: Long,
    val name: String,
    val path: String,
    val language: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val gitInitialized: Boolean = false,
)

/** Detected kind of a project (spec §44 Project Scanner). */
data class ProjectScan(
    val buildSystem: String?,
    val language: String,
    val frameworkHint: String?,
    val entryPoints: List<String>,
    val manifestFile: String?,
) {
    companion object {
        val MANIFESTS = listOf(
            "package.json", "build.gradle.kts", "build.gradle", "settings.gradle", "settings.gradle.kts",
            "pom.xml", "requirements.txt", "Cargo.toml", "Makefile", "CMakeLists.txt", "go.mod", "pyproject.toml"
        )
    }
}

/** File tree node for the Explorer (spec §11). */
data class FileNode(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0,
    val children: List<FileNode> = emptyList(),
    val gitStatus: Char? = null, // M A D ? null
)

/** Text search inside a project (spec §33). */
data class SearchHit(
    val file: String,
    val line: Int,
    val column: Int,
    val lineText: String,
)

data class ProjectSearchOptions(
    val query: String,
    val regex: Boolean = false,
    val caseSensitive: Boolean = false,
    val wholeWord: Boolean = false,
    val includeGlob: String? = null,
)
