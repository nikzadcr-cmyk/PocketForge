package com.pocketforge.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects WHERE isArchived = :archived ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAll(archived: Boolean = false): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE isPinned = 1 AND isArchived = 0 ORDER BY updatedAt DESC")
    fun observePinned(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun byId(id: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ProjectEntity): Long

    @Update
    suspend fun update(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE projects SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long = System.currentTimeMillis())

    @Query("UPDATE projects SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE projects SET isArchived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    @Query("UPDATE projects SET gitInitialized = :initialized WHERE id = :id")
    suspend fun setGitInitialized(id: Long, initialized: Boolean)

    @Query("SELECT * FROM projects ORDER BY name")
    suspend fun all(): List<ProjectEntity>
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE (:projectId IS NULL AND projectId IS NULL) OR projectId = :projectId ORDER BY pinned DESC, updatedAt DESC")
    fun observeForProject(projectId: Long?): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun byId(id: Long): ConversationEntity?

    @Insert
    suspend fun insert(entity: ConversationEntity): Long

    @Update
    suspend fun update(entity: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE conversations SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long = System.currentTimeMillis())
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    suspend fun forConversation(conversationId: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun byId(id: Long): MessageEntity?

    @Insert
    suspend fun insert(entity: MessageEntity): Long

    @Query("UPDATE messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: Long, content: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface AiProviderDao {
    @Query("SELECT * FROM ai_providers ORDER BY isDefault DESC, id ASC")
    fun observeAll(): Flow<List<AiProviderEntity>>

    @Query("SELECT * FROM ai_providers WHERE id = :id")
    suspend fun byId(id: Long): AiProviderEntity?

    @Query("SELECT * FROM ai_providers WHERE isDefault = 1 LIMIT 1")
    suspend fun findDefault(): AiProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AiProviderEntity): Long

    @Update
    suspend fun update(entity: AiProviderEntity)

    @Query("DELETE FROM ai_providers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE ai_providers SET isDefault = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setDefault(id: Long)
}

@Dao
interface AgentSessionDao {
    @Query("SELECT * FROM agent_sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<AgentSessionEntity>>

    @Query("SELECT * FROM agent_sessions WHERE id = :id")
    suspend fun byId(id: Long): AgentSessionEntity?

    @Insert
    suspend fun insert(entity: AgentSessionEntity): Long

    @Query("UPDATE agent_sessions SET state = :state, finishedAt = :finishedAt WHERE id = :id")
    suspend fun finish(id: Long, state: String, finishedAt: Long)

    @Query("UPDATE agent_sessions SET state = :state WHERE id = :id")
    suspend fun setState(id: Long, state: String)
}

@Dao
interface AgentActionDao {
    @Query("SELECT * FROM agent_actions WHERE sessionId = :sessionId ORDER BY at ASC, id ASC")
    fun observeForSession(sessionId: Long): Flow<List<AgentActionEntity>>

    @Query("SELECT * FROM agent_actions WHERE sessionId = :sessionId ORDER BY at ASC, id ASC")
    suspend fun forSession(sessionId: Long): List<AgentActionEntity>

    @Insert
    suspend fun insert(entity: AgentActionEntity): Long

    @Query("UPDATE agent_actions SET state = :state, detail = :detail WHERE id = :id")
    suspend fun update(id: Long, state: String, detail: String)
}

@Dao
interface AgentPatchDao {
    @Query("SELECT * FROM agent_patches WHERE sessionId = :sessionId AND resolved = 0 ORDER BY id ASC")
    suspend fun pending(sessionId: Long): List<AgentPatchEntity>

    @Insert
    suspend fun insert(entity: AgentPatchEntity): Long

    @Query("UPDATE agent_patches SET resolved = 1, accepted = :accepted WHERE sessionId = :sessionId AND filePath = :filePath AND resolved = 0")
    suspend fun resolve(sessionId: Long, filePath: String, accepted: Boolean)
}

@Dao
interface TerminalSessionDao {
    @Query("SELECT * FROM terminal_sessions ORDER BY lastUsedAt DESC")
    fun observeAll(): Flow<List<TerminalSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TerminalSessionEntity)

    @Query("DELETE FROM terminal_sessions WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM terminal_sessions")
    suspend fun clear()
}

@Dao
interface AppSettingDao {
    @Query("SELECT value FROM app_settings WHERE `key` = :key")
    suspend fun value(key: String): String?

    @Query("SELECT * FROM app_settings")
    fun observeAll(): Flow<List<AppSettingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: AppSettingEntity)

    @Query("DELETE FROM app_settings WHERE `key` = :key")
    suspend fun delete(key: String)
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY at DESC LIMIT 200")
    fun observeAll(): Flow<List<NotificationEntity>>

    @Insert
    suspend fun insert(entity: NotificationEntity): Long

    @Query("UPDATE notifications SET read = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM notifications")
    suspend fun clear()
}
