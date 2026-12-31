package com.ava2lon.tapchat.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TapChatMigrationTest {
    @Test
    fun migration2To3PreservesExistingMessagesAndCreatesReceiptTables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "tapchat-migration-v2-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val userId = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        val messageId = UUID.randomUUID()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(file, null)
        sqlite.execSQL("""CREATE TABLE user_profiles (
            user_id TEXT NOT NULL PRIMARY KEY, display_name TEXT NOT NULL, phone_number TEXT NOT NULL,
            avatar_url TEXT, status_message TEXT, created_at INTEGER NOT NULL, username TEXT,
            avatar_path TEXT, about TEXT, last_seen_at INTEGER, is_online INTEGER NOT NULL,
            updated_at INTEGER NOT NULL)""")
        sqlite.execSQL("""CREATE TABLE conversations (
            id TEXT NOT NULL PRIMARY KEY, title TEXT, isGroup INTEGER NOT NULL, avatarUrl TEXT,
            updated_at INTEGER NOT NULL, created_at INTEGER NOT NULL)""")
        sqlite.execSQL("CREATE INDEX index_conversations_updated_at ON conversations(updated_at)")
        sqlite.execSQL("""CREATE TABLE conversation_participants (
            conversation_id TEXT NOT NULL, user_id TEXT NOT NULL, joined_at INTEGER NOT NULL,
            PRIMARY KEY(conversation_id,user_id),
            FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(user_id) REFERENCES user_profiles(user_id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        sqlite.execSQL("CREATE INDEX index_conversation_participants_user_id ON conversation_participants(user_id)")
        sqlite.execSQL("""CREATE TABLE messages (
            id TEXT NOT NULL PRIMARY KEY, conversation_id TEXT NOT NULL, sender_id TEXT NOT NULL,
            direction TEXT NOT NULL, status TEXT NOT NULL, body TEXT NOT NULL, attachment_id TEXT,
            created_at INTEGER NOT NULL,
            FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(sender_id) REFERENCES user_profiles(user_id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        sqlite.execSQL("CREATE INDEX index_messages_conversation_id_created_at ON messages(conversation_id,created_at)")
        sqlite.execSQL("CREATE INDEX index_messages_sender_id ON messages(sender_id)")
        sqlite.execSQL("""CREATE TABLE attachment_metadata (
            id TEXT NOT NULL PRIMARY KEY, message_id TEXT NOT NULL, file_name TEXT NOT NULL,
            mime_type TEXT NOT NULL, size_bytes INTEGER NOT NULL, local_path TEXT, created_at INTEGER NOT NULL,
            FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        sqlite.execSQL("CREATE INDEX index_attachment_metadata_message_id ON attachment_metadata(message_id)")
        sqlite.execSQL("INSERT INTO user_profiles(user_id,display_name,phone_number,created_at,is_online,updated_at) VALUES(?,?,?,?,?,?)",
            arrayOf<Any>(userId.toString(), "Migration User", "", 1L, 0, 1L))
        sqlite.execSQL("INSERT INTO conversations(id,title,isGroup,updated_at,created_at) VALUES(?,?,?,?,?)",
            arrayOf<Any>(conversationId.toString(), "Existing chat", 0, 2L, 1L))
        sqlite.execSQL("INSERT INTO conversation_participants(conversation_id,user_id,joined_at) VALUES(?,?,?)",
            arrayOf<Any>(conversationId.toString(), userId.toString(), 1L))
        sqlite.execSQL("INSERT INTO messages(id,conversation_id,sender_id,direction,status,body,created_at) VALUES(?,?,?,?,?,?,?)",
            arrayOf<Any>(messageId.toString(), conversationId.toString(), userId.toString(), "Sent", "Sent", "keep this message", 3L))
        val legacyPendingId = UUID.randomUUID()
        sqlite.execSQL("INSERT INTO messages(id,conversation_id,sender_id,direction,status,body,created_at) VALUES(?,?,?,?,?,?,?)",
            arrayOf<Any>(legacyPendingId.toString(), conversationId.toString(), userId.toString(), "Sent", "Pending", "must not auto-replay", 4L))
        sqlite.version = 2
        sqlite.close()

        val database = Room.databaseBuilder(context, TapChatDatabase::class.java, name)
            .addMigrations(
                TapChatDatabase.MIGRATION_2_3,
                TapChatDatabase.MIGRATION_3_4,
                TapChatDatabase.MIGRATION_4_5,
                TapChatDatabase.MIGRATION_5_6,
                TapChatDatabase.MIGRATION_6_7,
                TapChatDatabase.MIGRATION_7_8
            )
            .build()
        try {
            val db = database.openHelper.writableDatabase
            val cursor = db.query("SELECT body,client_message_id FROM messages WHERE id=?", arrayOf(messageId.toString()))
            cursor.use {
                assertTrue(it.moveToFirst())
                assertEquals("keep this message", it.getString(0))
                assertEquals(messageId.toString(), it.getString(1))
            }
            val quarantined = db.query("SELECT reason FROM legacy_message_outbox_quarantine WHERE message_id=?", arrayOf(legacyPendingId.toString()))
            quarantined.use {
                assertTrue("Legacy pending row was not quarantined", it.moveToFirst())
                assertEquals("legacy_pending_without_verified_account_owner", it.getString(0))
            }
            val legacyStatus = db.query("SELECT status FROM messages WHERE id=?", arrayOf(legacyPendingId.toString()))
            legacyStatus.use {
                assertTrue(it.moveToFirst())
                assertEquals("Failed", it.getString(0))
            }
            val receiptTable = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='message_receipts'")
            receiptTable.use { assertTrue(it.moveToFirst()) }
            val reactionTable = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='message_reactions'")
            reactionTable.use { assertTrue(it.moveToFirst()) }
            listOf("message_outbox", "legacy_message_outbox_quarantine").forEach { table ->
                db.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)).use {
                    assertTrue("Missing $table after Room 7→8 migration", it.moveToFirst())
                }
            }
            val count = db.query("SELECT COUNT(*) FROM conversation_participants")
            count.use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migration2To4PreservesLegacyAttachmentMetadataAndCreatesMediaTransferTables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "tapchat-migration-v4-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val userId = UUID.randomUUID()
        val conversationId = UUID.randomUUID()
        val messageId = UUID.randomUUID()
        val attachmentId = UUID.randomUUID()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(file, null)
        sqlite.execSQL("""CREATE TABLE user_profiles (
            user_id TEXT NOT NULL PRIMARY KEY, display_name TEXT NOT NULL, phone_number TEXT NOT NULL,
            avatar_url TEXT, status_message TEXT, created_at INTEGER NOT NULL, username TEXT,
            avatar_path TEXT, about TEXT, last_seen_at INTEGER, is_online INTEGER NOT NULL,
            updated_at INTEGER NOT NULL)""")
        sqlite.execSQL("""CREATE TABLE conversations (
            id TEXT NOT NULL PRIMARY KEY, title TEXT, isGroup INTEGER NOT NULL, avatarUrl TEXT,
            updated_at INTEGER NOT NULL, created_at INTEGER NOT NULL)""")
        sqlite.execSQL("CREATE INDEX index_conversations_updated_at ON conversations(updated_at)")
        sqlite.execSQL("""CREATE TABLE conversation_participants (
            conversation_id TEXT NOT NULL, user_id TEXT NOT NULL, joined_at INTEGER NOT NULL,
            PRIMARY KEY(conversation_id,user_id),
            FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(user_id) REFERENCES user_profiles(user_id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        sqlite.execSQL("CREATE INDEX index_conversation_participants_user_id ON conversation_participants(user_id)")
        sqlite.execSQL("""CREATE TABLE messages (
            id TEXT NOT NULL PRIMARY KEY, conversation_id TEXT NOT NULL, sender_id TEXT NOT NULL,
            direction TEXT NOT NULL, status TEXT NOT NULL, body TEXT NOT NULL, attachment_id TEXT,
            created_at INTEGER NOT NULL,
            FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(sender_id) REFERENCES user_profiles(user_id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        sqlite.execSQL("CREATE INDEX index_messages_conversation_id_created_at ON messages(conversation_id,created_at)")
        sqlite.execSQL("CREATE INDEX index_messages_sender_id ON messages(sender_id)")
        sqlite.execSQL("""CREATE TABLE attachment_metadata (
            id TEXT NOT NULL PRIMARY KEY, message_id TEXT NOT NULL, file_name TEXT NOT NULL,
            mime_type TEXT NOT NULL, size_bytes INTEGER NOT NULL, local_path TEXT, created_at INTEGER NOT NULL,
            FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        sqlite.execSQL("CREATE INDEX index_attachment_metadata_message_id ON attachment_metadata(message_id)")
        sqlite.execSQL("INSERT INTO user_profiles(user_id,display_name,phone_number,created_at,is_online,updated_at) VALUES(?,?,?,?,?,?)",
            arrayOf<Any>(userId.toString(), "Migration User", "", 1L, 0, 1L))
        sqlite.execSQL("INSERT INTO conversations(id,title,isGroup,updated_at,created_at) VALUES(?,?,?,?,?)",
            arrayOf<Any>(conversationId.toString(), "Existing chat", 0, 2L, 1L))
        sqlite.execSQL("INSERT INTO conversation_participants(conversation_id,user_id,joined_at) VALUES(?,?,?)",
            arrayOf<Any>(conversationId.toString(), userId.toString(), 1L))
        sqlite.execSQL("INSERT INTO messages(id,conversation_id,sender_id,direction,status,body,created_at) VALUES(?,?,?,?,?,?,?)",
            arrayOf<Any>(messageId.toString(), conversationId.toString(), userId.toString(), "Sent", "Sent", "keep this message", 3L))
        sqlite.execSQL("INSERT INTO attachment_metadata(id,message_id,file_name,mime_type,size_bytes,local_path,created_at) VALUES(?,?,?,?,?,?,?)",
            arrayOf<Any?>(attachmentId.toString(), messageId.toString(), "legacy.pdf", "application/pdf", 120L, null, 4L))
        sqlite.version = 2
        sqlite.close()

        val database = Room.databaseBuilder(context, TapChatDatabase::class.java, name)
            .addMigrations(
                TapChatDatabase.MIGRATION_2_3,
                TapChatDatabase.MIGRATION_3_4,
                TapChatDatabase.MIGRATION_4_5,
                TapChatDatabase.MIGRATION_5_6,
                TapChatDatabase.MIGRATION_6_7,
                TapChatDatabase.MIGRATION_7_8
            )
            .build()
        try {
            val db = database.openHelper.writableDatabase
            val cursor = db.query(
                "SELECT file_name,mime_type,size_bytes,conversation_id,uploader_id,attachment_type FROM message_attachments WHERE id=?",
                arrayOf(attachmentId.toString())
            )
            cursor.use {
                assertTrue(it.moveToFirst())
                assertEquals("legacy.pdf", it.getString(0))
                assertEquals("application/pdf", it.getString(1))
                assertEquals(120L, it.getLong(2))
                assertEquals(conversationId.toString(), it.getString(3))
                assertEquals(userId.toString(), it.getString(4))
                assertEquals("DOCUMENT", it.getString(5))
            }
            listOf("media_uploads", "media_downloads").forEach { table ->
                db.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)).use {
                    assertTrue("Missing $table", it.moveToFirst())
                }
            }
            listOf("calls", "call_participants", "call_events").forEach { table ->
                db.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)).use {
                    assertTrue("Missing $table after Room 6→7 migration", it.moveToFirst())
                }
            }
            db.query("SELECT COUNT(*) FROM messages").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

}
