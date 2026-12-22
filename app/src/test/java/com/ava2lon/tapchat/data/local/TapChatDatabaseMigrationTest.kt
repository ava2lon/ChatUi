package com.ava2lon.tapchat.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TapChatDatabaseMigrationTest {

    @Test
    fun migration5To6_addsUploadProgressWithoutLosingLocalChatHistory() {
        val context = RuntimeEnvironment.getApplication()
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name("tapchat-migration-5-6-test.db")
            .callback(
                object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        createVersionFiveSchema(db)
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {
                        error("The test database must start at schema version 5.")
                    }
                }
            )
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)

        try {
            val db = helper.writableDatabase
            db.execSQL(
                """
                INSERT INTO conversations (
                    id, accountId, title, kind, updatedAt, lastMessagePreview,
                    unreadCount, lastReadAt, lastSyncedAt, lastSyncedMessageId
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("conversation-1", "account-1", "Existing chat", "DIRECT", 100L,
                    "Existing message", 2, null, 90L, "message-1")
            )
            db.execSQL(
                """
                INSERT INTO messages (
                    id, conversationId, senderId, accountId, body, createdAt,
                    editedAt, deletedAt, syncState, clientMessageId, messageType,
                    metadataJson, localAttachmentPath, storagePath, fileName,
                    mimeType, sizeBytes, attachmentState
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("message-1", "conversation-1", "user-1", "account-1",
                    "Keep this message", 101L, null, null, "SENT", "client-1",
                    "text", "{}", null, null, null, null, null, "NONE")
            )

            TapChatDatabase.MIGRATION_5_6.migrate(db)

            db.query(
                "SELECT uploadProgress FROM messages WHERE id = 'message-1'"
            ).use { cursor ->
                assertTrue("The original message should remain after migration.", cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            db.query(
                "SELECT title, lastMessagePreview, unreadCount FROM conversations WHERE id = 'conversation-1'"
            ).use { cursor ->
                assertTrue("The original conversation should remain after migration.", cursor.moveToFirst())
                assertEquals("Existing chat", cursor.getString(0))
                assertEquals("Existing message", cursor.getString(1))
                assertEquals(2, cursor.getInt(2))
            }
            db.query(
                "SELECT body, syncState, accountId FROM messages WHERE id = 'message-1'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Keep this message", cursor.getString(0))
                assertEquals("SENT", cursor.getString(1))
                assertEquals("account-1", cursor.getString(2))
            }
        } finally {
            helper.close()
            context.deleteDatabase("tapchat-migration-5-6-test.db")
        }
    }

    private fun createVersionFiveSchema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS conversations (
                id TEXT NOT NULL,
                accountId TEXT NOT NULL DEFAULT '',
                title TEXT,
                kind TEXT NOT NULL,
                updatedAt INTEGER NOT NULL,
                lastMessagePreview TEXT,
                unreadCount INTEGER NOT NULL DEFAULT 0,
                lastReadAt INTEGER,
                lastSyncedAt INTEGER,
                lastSyncedMessageId TEXT,
                PRIMARY KEY(id)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS messages (
                id TEXT NOT NULL,
                conversationId TEXT NOT NULL,
                senderId TEXT NOT NULL,
                accountId TEXT NOT NULL DEFAULT '',
                body TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                editedAt INTEGER,
                deletedAt INTEGER,
                syncState TEXT NOT NULL,
                clientMessageId TEXT NOT NULL,
                messageType TEXT NOT NULL DEFAULT 'text',
                metadataJson TEXT NOT NULL DEFAULT '{}',
                localAttachmentPath TEXT,
                storagePath TEXT,
                fileName TEXT,
                mimeType TEXT,
                sizeBytes INTEGER,
                attachmentState TEXT NOT NULL DEFAULT 'NONE',
                PRIMARY KEY(id)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_conversations_accountId_updatedAt ON conversations(accountId, updatedAt)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_accountId_conversationId_createdAt ON messages(accountId, conversationId, createdAt)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_accountId_syncState_createdAt ON messages(accountId, syncState, createdAt)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_accountId_attachmentState_createdAt ON messages(accountId, attachmentState, createdAt)"
        )
    }
}
