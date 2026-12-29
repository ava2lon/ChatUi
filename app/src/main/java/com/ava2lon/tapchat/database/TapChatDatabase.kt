package com.ava2lon.tapchat.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Conversation::class, ConversationParticipant::class, Message::class,
        UserProfile::class, AttachmentMetadata::class, MessageReceiptEntity::class,
        MessageReactionEntity::class
    ],
    version = 3,
    exportSchema = true
)
@TypeConverters(TapChatTypeConverters::class)
abstract class TapChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun conversationParticipantDao(): ConversationParticipantDao
    abstract fun messageDao(): MessageDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun attachmentMetadataDao(): AttachmentMetadataDao
    abstract fun messageReceiptDao(): MessageReceiptDao
    abstract fun messageReactionDao(): MessageReactionDao

    companion object {
        const val DATABASE_NAME = "tapchat.db"
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN username TEXT")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN avatar_path TEXT")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN about TEXT")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN last_seen_at INTEGER")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN is_online INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_profiles SET phone_number = '' WHERE phone_number IS NOT NULL")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN description TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN last_message_id TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN last_message_at INTEGER")
                db.execSQL("ALTER TABLE conversations ADD COLUMN unread_count INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN is_muted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversation_participants ADD COLUMN role TEXT NOT NULL DEFAULT 'member'")
                db.execSQL("ALTER TABLE conversation_participants ADD COLUMN last_read_at INTEGER")
                db.execSQL("ALTER TABLE conversation_participants ADD COLUMN muted_until INTEGER")
                db.execSQL("ALTER TABLE conversation_participants ADD COLUMN archived_at INTEGER")
                db.execSQL("ALTER TABLE conversation_participants ADD COLUMN pinned_at INTEGER")
                db.execSQL("ALTER TABLE conversation_participants ADD COLUMN is_active INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE messages ADD COLUMN client_message_id TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN reply_to_id TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN forwarded_from_message_id TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN updated_at INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN edited_at INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN deleted_at INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN metadata_json TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("UPDATE messages SET client_message_id = id WHERE client_message_id IS NULL")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_messages_sender_id_client_message_id ON messages(sender_id, client_message_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversation_participants_conversation_id_is_active ON conversation_participants(conversation_id, is_active)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS message_receipts (
                    message_id TEXT NOT NULL, user_id TEXT NOT NULL, delivered_at INTEGER, read_at INTEGER,
                    PRIMARY KEY(message_id,user_id),
                    FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_message_receipts_user_id ON message_receipts(user_id)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS message_reactions (
                    id TEXT NOT NULL PRIMARY KEY, message_id TEXT NOT NULL, user_id TEXT NOT NULL,
                    reaction TEXT NOT NULL, created_at INTEGER NOT NULL,
                    FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_message_reactions_message_id_user_id_reaction ON message_reactions(message_id,user_id,reaction)")
            }
        }
        @Volatile private var instance: TapChatDatabase? = null
        fun getInstance(context: Context): TapChatDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, TapChatDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build().also { instance = it }
        }
    }
}
