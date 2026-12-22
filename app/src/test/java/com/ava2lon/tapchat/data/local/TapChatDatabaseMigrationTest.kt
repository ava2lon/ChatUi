package com.ava2lon.tapchat.data.local

import androidx.room.Room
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
import kotlinx.coroutines.runBlocking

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


    @Test
    fun migration1To6_preservesExistingRowsAndAppliesEverySchemaChange() {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "tapchat-migration-1-6-test.db"
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(databaseName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        createVersionOneSchema(db)
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {
                        error("The test database must start at schema version 1.")
                    }
                }
            )
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)

        try {
            val db = helper.writableDatabase
            db.execSQL(
                """
                INSERT INTO conversations (id, title, kind, updatedAt, lastMessagePreview)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("legacy-conversation", "Legacy chat", "DIRECT", 100L, "Legacy preview")
            )
            db.execSQL(
                """
                INSERT INTO messages (
                    id, conversationId, senderId, body, createdAt, editedAt,
                    deletedAt, syncState, clientMessageId
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("legacy-message", "legacy-conversation", "legacy-user",
                    "Preserve this history", 101L, null, null, "SENT", "legacy-client-message")
            )

            listOf(
                TapChatDatabase.MIGRATION_1_2,
                TapChatDatabase.MIGRATION_2_3,
                TapChatDatabase.MIGRATION_3_4,
                TapChatDatabase.MIGRATION_4_5,
                TapChatDatabase.MIGRATION_5_6
            ).forEach { it.migrate(db) }

            db.query(
                """
                SELECT accountId, title, lastMessagePreview, unreadCount,
                       lastReadAt, lastSyncedAt, lastSyncedMessageId
                FROM conversations WHERE id = 'legacy-conversation'
                """.trimIndent()
            ).use { cursor ->
                assertTrue("The legacy conversation must survive the full upgrade.", cursor.moveToFirst())
                assertEquals("", cursor.getString(0))
                assertEquals("Legacy chat", cursor.getString(1))
                assertEquals("Legacy preview", cursor.getString(2))
                assertEquals(0, cursor.getInt(3))
                assertTrue(cursor.isNull(4))
                assertTrue(cursor.isNull(5))
                assertTrue(cursor.isNull(6))
            }

            db.query(
                """
                SELECT accountId, body, syncState, clientMessageId, messageType,
                       metadataJson, attachmentState, uploadProgress
                FROM messages WHERE id = 'legacy-message'
                """.trimIndent()
            ).use { cursor ->
                assertTrue("The legacy message must survive the full upgrade.", cursor.moveToFirst())
                assertEquals("", cursor.getString(0))
                assertEquals("Preserve this history", cursor.getString(1))
                assertEquals("SENT", cursor.getString(2))
                assertEquals("legacy-client-message", cursor.getString(3))
                assertEquals("text", cursor.getString(4))
                assertEquals("{}", cursor.getString(5))
                assertEquals("NONE", cursor.getString(6))
                assertEquals(0, cursor.getInt(7))
            }

            db.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_messages_accountId_attachmentState_createdAt'"
            ).use { cursor ->
                assertTrue("The attachment outbox index must exist after the full upgrade.", cursor.moveToFirst())
            }
        } finally {
            helper.close()
            context.deleteDatabase(databaseName)
        }
    }


    @Test
    fun roomDatabaseOpensAndValidatesAfterVersion1To6Migration() {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "tapchat-room-migration-1-6-test.db"
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(databaseName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        createVersionOneSchema(db)
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {
                        error("The test database must start at schema version 1.")
                    }
                }
            )
            .build()
        val legacyHelper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        var roomDatabase: TapChatDatabase? = null

        try {
            legacyHelper.writableDatabase.execSQL(
                """
                INSERT INTO conversations (id, title, kind, updatedAt, lastMessagePreview)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("room-legacy-conversation", "Room legacy chat", "DIRECT", 200L, "Room preview")
            )
            legacyHelper.writableDatabase.execSQL(
                """
                INSERT INTO messages (
                    id, conversationId, senderId, body, createdAt, editedAt,
                    deletedAt, syncState, clientMessageId
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("room-legacy-message", "room-legacy-conversation", "legacy-user",
                    "Room must preserve this", 201L, null, null, "SENT", "room-client-message")
            )
            legacyHelper.close()

            val database = Room.databaseBuilder(
                context,
                TapChatDatabase::class.java,
                databaseName
            ).addMigrations(
                TapChatDatabase.MIGRATION_1_2,
                TapChatDatabase.MIGRATION_2_3,
                TapChatDatabase.MIGRATION_3_4,
                TapChatDatabase.MIGRATION_4_5,
                TapChatDatabase.MIGRATION_5_6
            ).build()
            roomDatabase = database

            val migratedDb = database.openHelper.writableDatabase
            runBlocking {
                database.chatDao().getConversation("", "room-legacy-conversation").let { conversation ->
                    assertTrue("Room must read the migrated conversation.", conversation != null)
                    assertEquals("Room legacy chat", conversation?.title)
                    assertEquals("Room preview", conversation?.lastMessagePreview)
                }
            }
            migratedDb.query(
                "SELECT body, uploadProgress FROM messages WHERE id = 'room-legacy-message'"
            ).use { cursor ->
                assertTrue("Room must read the migrated message.", cursor.moveToFirst())
                assertEquals("Room must preserve this", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
        } finally {
            if (roomDatabase?.isOpen == true) roomDatabase?.close()
            legacyHelper.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun createVersionOneSchema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS conversations (
                id TEXT NOT NULL,
                title TEXT,
                kind TEXT NOT NULL,
                updatedAt INTEGER NOT NULL,
                lastMessagePreview TEXT,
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
                body TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                editedAt INTEGER,
                deletedAt INTEGER,
                syncState TEXT NOT NULL,
                clientMessageId TEXT NOT NULL,
                PRIMARY KEY(id)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_conversationId_createdAt ON messages(conversationId, createdAt)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_syncState_createdAt ON messages(syncState, createdAt)"
        )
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
