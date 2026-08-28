package com.pocketforge.app.data.repo

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.data.db.AppDatabase
import com.pocketforge.app.data.db.ConversationEntity
import com.pocketforge.app.data.db.MessageEntity
import com.pocketforge.app.data.db.NotificationEntity
import com.pocketforge.app.domain.model.AppNotification
import com.pocketforge.app.domain.model.ChatMessage
import com.pocketforge.app.domain.model.Conversation
import com.pocketforge.app.domain.model.MessageMode
import com.pocketforge.app.domain.repo.ChatRepository
import com.pocketforge.app.domain.repo.NotificationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private fun ConversationEntity.toModel() =
    Conversation(id = id, title = title, projectId = projectId, createdAt = createdAt, updatedAt = updatedAt, pinned = pinned)

private fun MessageEntity.toModel() = ChatMessage(
    id = id, conversationId = conversationId,
    role = try { ChatMessage.Role.valueOf(role) } catch (_: Exception) { ChatMessage.Role.ASSISTANT },
    content = content, createdAt = createdAt, model = model, sources = sources, attachedFiles = attachedFiles,
    mode = MessageMode.normalized(mode), agentSessionId = agentSessionId,
)

@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
) : ChatRepository {

    private val cDao get() = db.conversationDao()
    private val mDao get() = db.messageDao()

    override fun observeConversations(projectId: Long?): Flow<List<Conversation>> =
        cDao.observeForProject(projectId).map { list -> list.map { it.toModel() } }

    override fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        mDao.observeForConversation(conversationId).map { list -> list.map { it.toModel() } }

    override suspend fun newConversation(projectId: Long?, title: String): Conversation {
        val now = System.currentTimeMillis()
        val id = cDao.insert(ConversationEntity(title = title.ifBlank { "New chat" }, projectId = projectId, createdAt = now, updatedAt = now))
        return cDao.byId(id)!!.toModel()
    }

    override suspend fun renameConversation(id: Long, title: String) {
        cDao.byId(id)?.let { cDao.update(it.copy(title = title)) }
    }

    override suspend fun deleteConversation(id: Long) = cDao.delete(id)

    override suspend fun appendMessage(
        conversationId: Long,
        role: ChatMessage.Role,
        content: String,
        model: String?,
        sources: List<String>,
        attached: List<String>,
        mode: String,
        agentSessionId: Long?,
    ): ChatMessage {
        val id = mDao.insert(
            MessageEntity(
                conversationId = conversationId, role = role.name, content = content,
                createdAt = System.currentTimeMillis(), model = model, sources = sources, attachedFiles = attached,
                mode = MessageMode.normalized(mode), agentSessionId = agentSessionId,
            )
        )
        cDao.touch(conversationId)
        return mDao.byId(id)!!.toModel()
    }

    override suspend fun updateMessage(id: Long, content: String) {
        mDao.updateContent(id, content)
        mDao.byId(id)?.let { cDao.touch(it.conversationId) }
    }

    override suspend fun deleteMessage(id: Long) = mDao.delete(id)

    override suspend fun message(id: Long): ChatMessage? = mDao.byId(id)?.toModel()

    override suspend fun messages(conversationId: Long): List<ChatMessage> =
        mDao.forConversation(conversationId).map { it.toModel() }
}

@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
) : NotificationRepository {

    private val dao get() = db.notificationDao()

    override fun observe(): Flow<List<AppNotification>> =
        dao.observeAll().map { list ->
            list.map {
                AppNotification(
                    id = it.id, title = it.title, body = it.body, at = it.at, read = it.read,
                    kind = runCatching { AppNotification.Kind.valueOf(it.kind) }.getOrDefault(AppNotification.Kind.INFO),
                )
            }
        }

    override suspend fun add(title: String, body: String, kind: AppNotification.Kind) {
        dao.insert(NotificationEntity(title = title, body = body, at = System.currentTimeMillis(), kind = kind.name))
    }

    override suspend fun markAllRead() = dao.markAllRead()

    override suspend fun clear() = dao.clear()
}

/** Shared factory errors */
object RepoErrors {
    fun notFound(what: String) = AppError(AppError.Kind.NOT_FOUND, debugMessage = "$what not found")
    fun success() = AppResult.success(Unit)
}
