package com.pocketforge.app.di

import android.content.Context
import androidx.room.Room
import com.pocketforge.app.core.common.ApplicationScope
import com.pocketforge.app.core.common.DefaultDispatcher
import com.pocketforge.app.core.common.IoDispatcher
import com.pocketforge.app.core.security.CryptoManager
import com.pocketforge.app.data.db.AppDatabase
import com.pocketforge.app.data.repo.AgentRepositoryImpl
import com.pocketforge.app.data.repo.ChatRepositoryImpl
import com.pocketforge.app.data.repo.FileRepositoryImpl
import com.pocketforge.app.data.repo.NotificationRepositoryImpl
import com.pocketforge.app.data.repo.ProjectRepositoryImpl
import com.pocketforge.app.data.repo.ProviderRepositoryImpl
import com.pocketforge.app.domain.repo.AgentRepository
import com.pocketforge.app.domain.repo.ChatRepository
import com.pocketforge.app.domain.repo.FileRepository
import com.pocketforge.app.domain.repo.NotificationRepository
import com.pocketforge.app.domain.repo.ProjectRepository
import com.pocketforge.app.domain.repo.ProviderRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @DefaultDispatcher
    fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            // v1 is the initial schema; future versions MUST add proper Migrations here.
            // Destructive fallback keeps schema-mismatch from crash-looping end users.
            .fallbackToDestructiveMigration()
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides
    @Singleton
    fun cryptoManager(): CryptoManager = CryptoManager()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepoModule {
    @Binds abstract fun projectRepository(impl: ProjectRepositoryImpl): ProjectRepository
    @Binds abstract fun fileRepository(impl: FileRepositoryImpl): FileRepository
    @Binds abstract fun chatRepository(impl: ChatRepositoryImpl): ChatRepository
    @Binds abstract fun providerRepository(impl: ProviderRepositoryImpl): ProviderRepository
    @Binds abstract fun agentRepository(impl: AgentRepositoryImpl): AgentRepository
    @Binds abstract fun notificationRepository(impl: NotificationRepositoryImpl): NotificationRepository
}
