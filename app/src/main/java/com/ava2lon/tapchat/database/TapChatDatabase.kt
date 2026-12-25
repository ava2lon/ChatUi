package com.ava2lon.tapchat.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.SupportSQLiteDatabase
import java.util.concurrent.locks.ReentrantReadWriteLock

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
abstract class TapChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun conversationParticipantDao(): ConversationParticipantDao
    abstract fun messageDao(): MessageDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun attachmentMetadataDao(): AttachmentMetadataDao

    private volatile var instance: TapChatDatabase? = null
    private val lock = ReentrantReadWriteLock()

    companion object {
        const val DATABASE_NAME = "tapchat.db"

        fun getInstance(context: Context): TapChatDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context).also { instance = it }
            }
        }

        private fun buildDatabase(context: Context): TapChatDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                TapChatDatabase::class.java,
                DATABASE_NAME
            )
                .addTypeConverters(TypeConverters())
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // Schema created. Migration strategy: bump `version` and add
                        // Migration objects here when the schema evolves.
                    }
                })
                .build()
        }
    }

    // Phase 1 migration strategy: schema version 1 is the baseline. Future schema
    // changes must add a Migration (e.g. 1 -> 2) and increment `version` above.
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Placeholder for future migrations. Do not drop tables.
        }
    }
}
