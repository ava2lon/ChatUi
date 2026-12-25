package com.ava2lon.tapchat.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Conversation::class,
        ConversationParticipant::class,
        Message::class,
        UserProfile::class,
        AttachmentMetadata::class
    ],
    version = 1,
    exportSchema = true
)
@androidx.room.TypeConverters(TapChatTypeConverters::class)
abstract class TapChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun conversationParticipantDao(): ConversationParticipantDao
    abstract fun messageDao(): MessageDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun attachmentMetadataDao(): AttachmentMetadataDao

    companion object {
        const val DATABASE_NAME = "tapchat.db"

        @Volatile
        private var instance: TapChatDatabase? = null

        fun getInstance(context: Context): TapChatDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TapChatDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
    }
}
