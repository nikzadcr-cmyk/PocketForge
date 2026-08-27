package com.pocketforge.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * PocketForge database (spec §65).
 * v1 initial schema. Future schema changes MUST ship as Migrations — never
 * destructive fallbacks in production.
 */
@Database(
    entities = [
        ProjectEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        AiProviderEntity::class,
        AgentSessionEntity::class,
        AgentActionEntity::class,
        AgentPatchEntity::class,
        TerminalSessionEntity::class,
        AppSettingEntity::class,
        NotificationEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun aiProviderDao(): AiProviderDao
    abstract fun agentSessionDao(): AgentSessionDao
    abstract fun agentActionDao(): AgentActionDao
    abstract fun agentPatchDao(): AgentPatchDao
    abstract fun terminalSessionDao(): TerminalSessionDao
    abstract fun appSettingDao(): AppSettingDao
    abstract fun notificationDao(): NotificationDao

    companion object {
        const val NAME = "pocketforge.db"
    }
}
