package com.ava2lon.tapchat.di

import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.data.local.MessageLocalDataSource
import com.ava2lon.tapchat.data.repository.ConversationRepositoryImpl
import com.ava2lon.tapchat.data.repository.MessageRepositoryImpl
import com.ava2lon.tapchat.database.ConversationDao
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.domain.usecase.GetConversations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {
    @Provides
    @Singleton
    fun provideConversationLocalDataSource(
        conversationDao: ConversationDao,
        messageDao: MessageDao
    ): ConversationLocalDataSource = ConversationLocalDataSource(conversationDao, messageDao)

    @Provides
    @Singleton
    fun provideConversationRepository(local: ConversationLocalDataSource): ConversationRepository =
        ConversationRepositoryImpl(local)

    @Provides
    @Singleton
    fun provideMessageLocalDataSource(messageDao: MessageDao): MessageLocalDataSource =
        MessageLocalDataSource(messageDao)

    @Provides
    @Singleton
    fun provideMessageRepository(local: MessageLocalDataSource): MessageRepository =
        MessageRepositoryImpl(local)

    @Provides
    @Singleton
    fun provideGetConversations(repository: ConversationRepository): GetConversations =
        GetConversations(repository)
}
