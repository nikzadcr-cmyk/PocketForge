package com.pocketforge.app.data.repo

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.core.common.PathUtils
import com.pocketforge.app.core.security.SecretScanner
import com.pocketforge.app.data.db.AppDatabase
import com.pocketforge.app.data.db.ProjectEntity
import com.pocketforge.app.data.fs.WorkspaceManager
import com.pocketforge.app.domain.model.FileNode
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.model.ProjectScan
import com.pocketforge.app.domain.model.ProjectSearchOptions
import com.pocketforge.app.domain.model.SearchHit
import com.pocketforge.app.domain.repo.FileRepository
import com.pocketforge.app.domain.repo.ProjectRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.regex.Pattern
import javax.inject.Inject
import javax.inject.Singleton

private fun ProjectEntity.toModel() = Project(
    id = id, name = name, path = path, language = language,
    createdAt = createdAt, updatedAt = updatedAt,
    isPinned = isPinned, isArchived = isArchived, gitInitialized = gitInitialized,
)

@Singleton
class ProjectRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val workspace: WorkspaceManager,
    private val files: FileRepositoryImpl,
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) : ProjectRepository {

    private val dao get() = db.projectDao()

    override fun observeProjects(includeArchived: Boolean): Flow<List<Project>> =
        dao.observeAll(includeArchived).map { list -> list.map { it.toModel() } }

    override fun observePinned(): Flow<List<Project>> =
        dao.observePinned().map { list -> list.map { it.toModel() } }

    override suspend fun createProject(name: String, template: String, language: String): AppResult<Project> =
        withContext(io) {
            if (name.isBlank()) return@withContext AppResult.failure(
                AppError(AppError.Kind.VALIDATION, debugMessage = "Empty project name")
            )
            val dir = workspace.newProjectDirectory(name)
            TemplateScaffold.apply(dir, template, name)
            val now = System.currentTimeMillis()
            val id = dao.insert(
                ProjectEntity(name = name.trim(), path = dir.absolutePath, language = language, createdAt = now, updatedAt = now)
            )
            AppResult.success(dao.byId(id)!!.toModel())
        }

    /** Registers an existing directory (e.g. a fresh git clone) as a project. */
    suspend fun createProjectFromDirectory(path: String, name: String, gitInitialized: Boolean): AppResult<Project> =
        withContext(io) {
            if (!File(path).isDirectory) return@withContext AppResult.failure(
                AppError(AppError.Kind.NOT_FOUND, debugMessage = "directory missing")
            )
            val now = System.currentTimeMillis()
            val id = dao.insert(
                ProjectEntity(
                    name = name, path = path, language = "Git",
                    createdAt = now, updatedAt = now, gitInitialized = gitInitialized,
                )
            )
            AppResult.success(dao.byId(id)!!.toModel())
        }

    override suspend fun getProject(id: Long): Project? = dao.byId(id)?.toModel()

    override suspend fun renameProject(id: Long, newName: String): AppResult<Project> = withContext(io) {
        val entity = dao.byId(id) ?: return@withContext AppResult.failure(AppError(AppError.Kind.NOT_FOUND))
        val oldDir = File(entity.path)
        val newDir = File(oldDir.parentFile, newName.replace(Regex("[/\\\\]"), "_"))
        if (!oldDir.renameTo(newDir)) {
            return@withContext AppResult.failure(AppError(AppError.Kind.IO, debugMessage = "rename failed"))
        }
        dao.update(entity.copy(name = newName.trim(), path = newDir.absolutePath, updatedAt = System.currentTimeMillis()))
        AppResult.success(dao.byId(id)!!.toModel())
    }

    override suspend fun deleteProject(id: Long): AppResult<Unit> = withContext(io) {
        val entity = dao.byId(id) ?: return@withContext AppResult.failure(AppError(AppError.Kind.NOT_FOUND))
        File(entity.path).deleteRecursively()
        dao.delete(id)
        AppResult.success(Unit)
    }

    override suspend fun duplicateProject(id: Long): AppResult<Project> = withContext(io) {
        val entity = dao.byId(id) ?: return@withContext AppResult.failure(AppError(AppError.Kind.NOT_FOUND))
        val src = File(entity.path)
        val dst = workspace.newProjectDirectory(entity.name + " copy")
        src.copyRecursively(dst, overwrite = false)
        val now = System.currentTimeMillis()
        val newId = dao.insert(
            ProjectEntity(name = entity.name + " copy", path = dst.absolutePath, language = entity.language, createdAt = now, updatedAt = now)
        )
        AppResult.success(dao.byId(newId)!!.toModel())
    }

    override suspend fun archiveProject(id: Long, archived: Boolean) = dao.setArchived(id, archived)

    override suspend fun setPinned(id: Long, pinned: Boolean) = dao.setPinned(id, pinned)

    override suspend fun touch(id: Long) = dao.touch(id)

    suspend fun markGitInitialized(id: Long) {
        dao.setGitInitialized(id, true)
    }

    override suspend fun importZip(zipFile: File, projectName: String): AppResult<Project> = withContext(io) {
        runCatching {
            val (dir, count) = workspace.unzipToNewProjectDir(zipFile, projectName)
            if (count == 0) error("Archive is empty or unreadable")
            val now = System.currentTimeMillis()
            val id = dao.insert(
                ProjectEntity(name = projectName.trim(), path = dir.absolutePath, language = "Imported", createdAt = now, updatedAt = now)
            )
            dao.byId(id)!!.toModel()
        }.fold(
            { AppResult.success(it) },
            { e ->
                if (e is SecurityException) AppResult.failure(AppError(AppError.Kind.SECURITY, debugMessage = e.message))
                else AppResult.failure(AppError(AppError.Kind.IO, debugMessage = e.message, cause = e))
            },
        )
    }

    override suspend fun exportProjectZip(id: Long, destination: File): AppResult<File> = withContext(io) {
        val project = dao.byId(id)?.toModel()
            ?: return@withContext AppResult.failure(AppError(AppError.Kind.NOT_FOUND))
        workspace.zip(project, listOf(""), destination)
        // Secret scan on export (spec §63)
        val findings = SecretScanner.scanTree(workspace.projectDir(project))
        if (findings.isNotEmpty()) {
            return@withContext AppResult.failure(
                AppError(AppError.Kind.SECURITY, debugMessage = "Possible secrets: " + findings.take(5).joinToString { "${it.file}:${it.line} ${it.rule}" })
            )
        }
        AppResult.success(destination)
    }

    override suspend fun scanProject(id: Long): ProjectScan? =
        dao.byId(id)?.toModel()?.let { workspace.analyze(it) }

    override fun workspaceRoot(project: Project): File = workspace.projectDir(project)
}

@Singleton
class FileRepositoryImpl @Inject constructor(
    private val workspace: WorkspaceManager,
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) : FileRepository {

    override fun listTree(project: Project, maxEntries: Int): FileNode = workspace.listTree(project, maxEntries)

    override suspend fun createFile(project: Project, relativePath: String, content: String) =
        runCatchingFile { workspace.createFile(project, relativePath, content) }

    override suspend fun createDirectory(project: Project, relativePath: String) =
        runCatchingFile { workspace.createDirectory(project, relativePath) }

    override suspend fun rename(project: Project, relativePath: String, newName: String) =
        runCatchingFile { workspace.rename(project, relativePath, newName) }

    override suspend fun delete(project: Project, relativePaths: List<String>): AppResult<Int> =
        withContext(io) {
            runCatching { workspace.delete(project, relativePaths) }
                .fold({ AppResult.success(it) }, { AppResult.failure(toFileError(it)) })
        }

    override suspend fun copy(project: Project, from: String, toDir: String) =
        runCatchingFile { workspace.copy(project, from, toDir) }

    override suspend fun move(project: Project, from: String, toDir: String) =
        runCatchingFile { workspace.move(project, from, toDir) }

    override suspend fun duplicate(project: Project, relativePath: String) =
        runCatchingFile { workspace.duplicate(project, relativePath) }

    override suspend fun readText(project: Project, relativePath: String): AppResult<String> = withContext(io) {
        runCatching {
            val f = workspace.fileFor(project, relativePath)
            if (!f.exists()) error("not found")
            if (PathUtils.looksBinary(f)) error("binary")
            f.readText()
        }.fold(
            { AppResult.success(it) },
            { AppResult.failure(toFileError(it)) },
        )
    }

    override suspend fun writeText(project: Project, relativePath: String, content: String): AppResult<Unit> =
        withContext(io) {
            runCatching { workspace.writeText(project, relativePath, content) }
                .fold({ AppResult.success(Unit) }, { AppResult.failure(toFileError(it)) })
        }

    override fun fileFor(project: Project, relativePath: String): File = workspace.fileFor(project, relativePath)

    override suspend fun zip(project: Project, entries: List<String>, destination: File): AppResult<File> =
        withContext(io) {
            runCatching { workspace.zip(project, entries, destination); destination }
                .fold({ AppResult.success(it) }, { AppResult.failure(toFileError(it)) })
        }

    override suspend fun unzip(project: Project, zipFile: File, intoDir: String): AppResult<Int> =
        withContext(io) {
            runCatching { workspace.unzip(project, zipFile, intoDir) }
                .fold({ AppResult.success(it) }, { AppResult.failure(toFileError(it)) })
        }

    override suspend fun search(project: Project, options: ProjectSearchOptions): List<SearchHit> = withContext(io) {
        val base = workspace.projectDir(project)
        if (options.query.isBlank()) return@withContext emptyList()
        val pattern: Pattern = try {
            val flags = if (options.caseSensitive) 0 else Pattern.CASE_INSENSITIVE
            val body = if (options.regex) options.query else Pattern.quote(options.query)
            val wrapped = if (options.wholeWord) "\\b(?:$body)\\b" else body
            Pattern.compile(wrapped, flags)
        } catch (_: Exception) {
            return@withContext emptyList()
        }

        val hits = mutableListOf<SearchHit>()
        base.walkTopDown()
            .onEnter { it.name != ".git" && it.name != "build" && it.name != "node_modules" }
            .filter { it.isFile && it.length() < 1 shl 20 && PathUtils.isEditable(it.name) }
            .forEach { file ->
                runCatching {
                    file.useLines { lines ->
                        lines.forEachIndexed { idx, line ->
                            val m = pattern.matcher(line)
                            while (m.find()) {
                                hits += SearchHit(rel(base, file), idx + 1, m.start() + 1, line.take(400))
                                if (options.wholeWord || !options.regex) break
                            }
                            if (hits.size >= 500) return@forEachIndexed
                        }
                    }
                }
                if (hits.size >= 500) return@withContext hits
            }
        hits
    }

    override suspend fun fileNameSearch(project: Project, query: String): List<String> = withContext(io) {
        val base = workspace.projectDir(project)
        if (query.isBlank()) return@withContext emptyList()
        base.walkTopDown()
            .onEnter { it.name != ".git" && it.name != "build" && it.name != "node_modules" }
            .filter { it.isFile && it.name.contains(query, ignoreCase = true) }
            .take(100)
            .map { rel(base, it) }
            .toList()
    }

    private fun rel(base: File, f: File) = PathUtils.relativeTo(base, f) ?: f.name

    private inline fun runCatchingFile(block: () -> File): AppResult<File> =
        runCatching { block() }.fold(
            { AppResult.success(it) },
            { AppResult.failure(toFileError(it)) },
        )

    private fun toFileError(e: Throwable): AppError = when (e) {
        is SecurityException -> AppError(AppError.Kind.SECURITY, debugMessage = e.message, cause = e)
        is NoSuchElementException -> AppError(AppError.Kind.NOT_FOUND, debugMessage = "missing", cause = e)
        is IllegalStateException -> AppError(AppError.Kind.VALIDATION, debugMessage = e.message, cause = e)
        else -> AppError(AppError.Kind.IO, debugMessage = e.message, cause = e)
    }
}
