package com.ava2lon.tapchat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [ConversationEntity::class, MessageEntity::class], version = 6, exportSchema = true)
abstract class TapChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        /**
         * Preserve existing rows but leave their accountId empty. They are not
         * visible to any authenticated account until an explicit safe migration
         * or account ownership decision is made.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN accountId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN accountId TEXT NOT NULL DEFAULT ''")
                db.execSQL("DROP INDEX IF EXISTS index_messages_conversationId_createdAt")
                db.execSQL("DROP INDEX IF EXISTS index_messages_syncState_createdAt")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_accountId_updatedAt ON conversations(accountId, updatedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_accountId_conversationId_createdAt ON messages(accountId, conversationId, createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_accountId_syncState_createdAt ON messages(accountId, syncState, createdAt)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN unreadCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN lastReadAt INTEGER")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN lastSyncedAt INTEGER")
                db.execSQL("ALTER TABLE conversations ADD COLUMN lastSyncedMessageId TEXT")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN uploadProgress INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN messageType TEXT NOT NULL DEFAULT 'text'")
                db.execSQL("ALTER TABLE messages ADD COLUMN metadataJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE messages ADD COLUMN localAttachmentPath TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN storagePath TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN fileName TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN mimeType TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN sizeBytes INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentState TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_accountId_attachmentState_createdAt ON messages(accountId, attachmentState, createdAt)")
            }
        }
    }
}
