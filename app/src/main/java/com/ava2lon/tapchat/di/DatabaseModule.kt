package com.ava2lon.tapchat.di

import android.content.Context
import com.ava2lon.tapchat.database.AttachmentMetadataDao
import com.ava2lon.tapchat.database.ConversationDao
import com.ava2lon.tapchat.database.ConversationParticipantDao
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.database.TapChatDatabase
import com.ava2lon.tapchat.database.UserProfileDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TapChatDatabase =
        TapChatDatabase.getInstance(context)

    @Provides
    @Singleton
    fun provideConversationDao(db: TapChatDatabase): ConversationDao = db.conversationDao()

    @Provides
    @Singleton
    fun provideConversationParticipantDao(db: TapChatDatabase): ConversationParticipantDao =
        db.conversationParticipantDao()

    @Provides
    @Singleton
    fun provideMessageDao(db: TapChatDatabase): MessageDao = db.messageDao()

    @Provides
    @Singleton
    fun provideUserProfileDao(db: TapChatDatabase): UserProfileDao = db.userProfileDao()

    @Provides
    @Singleton
    fun provideAttachmentMetadataDao(db: TapChatDatabase): AttachmentMetadataDao =
        db.attachmentMetadataDao()
}
