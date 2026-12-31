package com.ava2lon.tapchat.di

import android.content.Context
import com.ava2lon.tapchat.database.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TapChatDatabase = TapChatDatabase.getInstance(context)
    @Provides @Singleton fun provideConversationDao(db: TapChatDatabase): ConversationDao = db.conversationDao()
    @Provides @Singleton fun provideConversationParticipantDao(db: TapChatDatabase): ConversationParticipantDao = db.conversationParticipantDao()
    @Provides @Singleton fun provideMessageDao(db: TapChatDatabase): MessageDao = db.messageDao()
    @Provides @Singleton fun provideUserProfileDao(db: TapChatDatabase): UserProfileDao = db.userProfileDao()
    @Provides @Singleton fun provideAttachmentMetadataDao(db: TapChatDatabase): AttachmentMetadataDao = db.attachmentMetadataDao()
    @Provides @Singleton fun provideMessageReceiptDao(db: TapChatDatabase): MessageReceiptDao = db.messageReceiptDao()
    @Provides @Singleton fun provideMessageReactionDao(db: TapChatDatabase): MessageReactionDao = db.messageReactionDao()
    @Provides @Singleton fun provideMediaAttachmentDao(db: TapChatDatabase): MediaAttachmentDao = db.mediaAttachmentDao()
    @Provides @Singleton fun provideMediaTransferDao(db: TapChatDatabase): MediaTransferDao = db.mediaTransferDao()
    @Provides @Singleton fun provideCallDao(db: TapChatDatabase): CallDao = db.callDao()
    @Provides @Singleton fun provideCallParticipantDao(db: TapChatDatabase): CallParticipantDao = db.callParticipantDao()
    @Provides @Singleton fun provideCallEventDao(db: TapChatDatabase): CallEventDao = db.callEventDao()
    @Provides @Singleton fun provideMessageOutboxDao(db: TapChatDatabase): MessageOutboxDao = db.messageOutboxDao()
}
