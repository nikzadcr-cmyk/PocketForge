package com.pocketforge.app.domain.repo

import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.domain.model.*
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Project repository (spec §10). */
interface ProjectRepository {
    fun observeProjects(includeArchived: Boolean = false): Flow<List<Project>>
    fun observePinned(): Flow<List<Project>>
    suspend fun createProject(name: String, template: String, language: String): AppResult<Project>
    suspend fun getProject(id: Long): Project?
    suspend fun renameProject(id: Long, newName: String): AppResult<Project>
    suspend fun deleteProject(id: Long): AppResult<Unit>
    suspend fun duplicateProject(id: Long): AppResult<Project>
    suspend fun archiveProject(id: Long, archived: Boolean)
    suspend fun setPinned(id: Long, pinned: Boolean)
    suspend fun touch(id: Long)
    suspend fun importZip(zipFile: File, projectName: String): AppResult<Project>
    suspend fun exportProjectZip(id: Long, destination: File): AppResult<File>
    suspend fun scanProject(id: Long): ProjectScan?
    fun workspaceRoot(project: Project): File
}

/** File operations (spec §11). All paths are project-relative and sandboxed. */
interface FileRepository {
    fun listTree(project: Project, maxEntries: Int = 4000): FileNode
    suspend fun createFile(project: Project, relativePath: String, content: String = ""): AppResult<File>
    suspend fun createDirectory(project: Project, relativePath: String): AppResult<File>
    suspend fun rename(project: Project, relativePath: String, newName: String): AppResult<File>
    suspend fun delete(project: Project, relativePaths: List<String>): AppResult<Int>
    suspend fun copy(project: Project, from: String, toDir: String): AppResult<File>
    suspend fun move(project: Project, from: String, toDir: String): AppResult<File>
    suspend fun duplicate(project: Project, relativePath: String): AppResult<File>
    suspend fun readText(project: Project, relativePath: String): AppResult<String>
    suspend fun writeText(project: Project, relativePath: String, content: String): AppResult<Unit>
    fun fileFor(project: Project, relativePath: String): File
    suspend fun zip(project: Project, entries: List<String>, destination: File): AppResult<File>
    suspend fun unzip(project: Project, zipFile: File, intoDir: String): AppResult<Int>
    suspend fun search(project: Project, options: ProjectSearchOptions): List<SearchHit>
    suspend fun fileNameSearch(project: Project, query: String): List<String>
}

/** Chat persistence + streaming (spec §18). */
interface ChatRepository {
    fun observeConversations(projectId: Long?): Flow<List<Conversation>>
    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>>
    suspend fun newConversation(projectId: Long?, title: String): Conversation
    suspend fun renameConversation(id: Long, title: String)
    suspend fun deleteConversation(id: Long)
    suspend fun appendMessage(conversationId: Long, role: ChatMessage.Role, content: String, model: String? = null, sources: List<String> = emptyList(), attached: List<String> = emptyList(), mode: String = com.pocketforge.app.domain.model.MessageMode.CHAT, agentSessionId: Long? = null): ChatMessage
    suspend fun updateMessage(id: Long, content: String)
    suspend fun deleteMessage(id: Long)
    suspend fun message(id: Long): ChatMessage?
    suspend fun messages(conversationId: Long): List<ChatMessage>
}

/** AI providers (spec §19–21). */
interface ProviderRepository {
    fun observeProviders(): Flow<List<AiProviderConfig>>
    suspend fun upsert(provider: AiProviderConfig, plainApiKey: String?): AppResult<Long>
    suspend fun delete(id: Long)
    suspend fun get(id: Long): AiProviderConfig?
    suspend fun defaultProvider(): AiProviderConfig?
    suspend fun setDefault(id: Long)
    suspend fun testConnection(provider: AiProviderConfig, plainApiKey: String?): ProviderTestResult
    suspend fun decryptKey(provider: AiProviderConfig): String
}

/** Git operations (spec §31, §62). */
interface GitRepository {
    suspend fun init(project: Project): AppResult<Unit>
    suspend fun status(project: Project): AppResult<List<GitStatusEntry>>
    suspend fun stage(project: Project, paths: List<String>): AppResult<Unit>
    suspend fun stageAll(project: Project): AppResult<Unit>
    suspend fun commit(project: Project, message: String, authorName: String, authorEmail: String): AppResult<String>
    suspend fun diff(project: Project): AppResult<GitDiffResult>
    suspend fun cloneRepository(url: String, intoProjectName: String, token: String?): AppResult<Project>
    suspend fun pull(project: Project, token: String?): AppResult<Unit>
    suspend fun push(project: Project, token: String?): AppResult<Unit>
    suspend fun branches(project: Project): List<String>
    suspend fun checkout(project: Project, branch: String, create: Boolean): AppResult<Unit>
    suspend fun log(project: Project, maxCount: Int = 50): List<GitCommitInfo>
    suspend fun isRepository(project: Project): Boolean
}

/** Web search (spec §30). */
interface WebSearchRepository {
    suspend fun search(query: String, maxResults: Int = 8): AppResult<List<WebSearchHit>>
}

/** Agent persistence (spec §22–29, §65). */
interface AgentRepository {
    fun observeSessions(): Flow<List<AgentSessionInfo>>
    fun observeActivity(sessionId: Long): Flow<List<AgentActivityItem>>
    suspend fun startSession(projectId: Long?, goal: String): AgentSessionInfo
    suspend fun finishSession(id: Long, state: AgentSessionInfo.State)
    suspend fun logActivity(sessionId: Long, toolName: String?, title: String, detail: String, state: AgentActivityItem.State): AgentActivityItem
    suspend fun updateActivity(id: Long, state: AgentActivityItem.State, detail: String)
    suspend fun pendingPatches(sessionId: Long): List<AgentPatch>
    suspend fun storePatch(sessionId: Long, patch: AgentPatch)
    suspend fun resolvePatch(sessionId: Long, filePath: String, accepted: Boolean)
}

/** Notifications center (spec §57). */
interface NotificationRepository {
    fun observe(): Flow<List<AppNotification>>
    suspend fun add(title: String, body: String, kind: AppNotification.Kind)
    suspend fun markAllRead()
    suspend fun clear()
}
