package com.ava2lon.tapchat.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
            arrayOf(userId.toString(), "Migration User", "", 1L, 0, 1L))
        sqlite.execSQL("INSERT INTO conversations(id,title,isGroup,updated_at,created_at) VALUES(?,?,?,?,?)",
            arrayOf(conversationId.toString(), "Existing chat", 0, 2L, 1L))
        sqlite.execSQL("INSERT INTO conversation_participants(conversation_id,user_id,joined_at) VALUES(?,?,?)",
            arrayOf(conversationId.toString(), userId.toString(), 1L))
        sqlite.execSQL("INSERT INTO messages(id,conversation_id,sender_id,direction,status,body,created_at) VALUES(?,?,?,?,?,?,?)",
            arrayOf(messageId.toString(), conversationId.toString(), userId.toString(), "Sent", "Sent", "keep this message", 3L))
        sqlite.version = 2
        sqlite.close()

        val database = Room.databaseBuilder(context, TapChatDatabase::class.java, name)
            .addMigrations(TapChatDatabase.MIGRATION_2_3)
            .build()
        try {
            val db = database.openHelper.writableDatabase
            val cursor = db.query("SELECT body,client_message_id FROM messages WHERE id=?", arrayOf(messageId.toString()))
            cursor.use {
                assertEquals(true, it.moveToFirst())
                assertEquals("keep this message", it.getString(0))
                assertEquals(messageId.toString(), it.getString(1))
            }
            val receiptTable = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='message_receipts'")
            receiptTable.use { assertEquals(true, it.moveToFirst()) }
            val reactionTable = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='message_reactions'")
            reactionTable.use { assertEquals(true, it.moveToFirst()) }
            val count = db.query("SELECT COUNT(*) FROM conversation_participants")
            count.use { assertEquals(true, it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
