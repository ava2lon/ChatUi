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
        MessageReactionEntity::class, MediaUploadEntity::class, MediaDownloadEntity::class,
        CallEntity::class, CallParticipantEntity::class, CallEventEntity::class,
        MessageOutboxEntity::class, LegacyMessageOutboxQuarantineEntity::class
    ],
    version = 8,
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
    abstract fun mediaAttachmentDao(): MediaAttachmentDao
    abstract fun mediaTransferDao(): MediaTransferDao
    abstract fun callDao(): CallDao
    abstract fun callParticipantDao(): CallParticipantDao
    abstract fun callEventDao(): CallEventDao
    abstract fun messageOutboxDao(): MessageOutboxDao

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
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN message_type TEXT NOT NULL DEFAULT 'text'")
                db.execSQL("DROP INDEX IF EXISTS index_attachment_metadata_message_id")
                db.execSQL("ALTER TABLE attachment_metadata RENAME TO message_attachments")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN waveform_json TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN conversation_id TEXT NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000'")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN uploader_id TEXT NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000'")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN attachment_type TEXT NOT NULL DEFAULT 'DOCUMENT'")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN storage_path TEXT")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN width INTEGER")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN height INTEGER")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN duration_ms INTEGER")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN thumbnail_storage_path TEXT")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN checksum_sha256 TEXT")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN transfer_state TEXT NOT NULL DEFAULT 'AVAILABLE'")
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN error_message TEXT")
                db.execSQL("""UPDATE message_attachments
                    SET conversation_id = (SELECT conversation_id FROM messages WHERE messages.id = message_attachments.message_id),
                        uploader_id = (SELECT sender_id FROM messages WHERE messages.id = message_attachments.message_id)
                    WHERE EXISTS (SELECT 1 FROM messages WHERE messages.id = message_attachments.message_id)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_message_attachments_message_id ON message_attachments(message_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_message_attachments_conversation_id_created_at ON message_attachments(conversation_id,created_at)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_message_attachments_storage_path ON message_attachments(storage_path)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS media_uploads (
                    operation_id TEXT NOT NULL PRIMARY KEY,
                    attachment_id TEXT NOT NULL,
                    conversation_id TEXT NOT NULL,
                    message_id TEXT NOT NULL,
                    source_uri TEXT NOT NULL,
                    staged_path TEXT,
                    storage_path TEXT,
                    status TEXT NOT NULL,
                    bytes_total INTEGER NOT NULL,
                    bytes_uploaded INTEGER NOT NULL DEFAULT 0,
                    attempt_count INTEGER NOT NULL DEFAULT 0,
                    last_error TEXT,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    FOREIGN KEY(attachment_id) REFERENCES message_attachments(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_uploads_attachment_id ON media_uploads(attachment_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_uploads_status ON media_uploads(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_uploads_conversation_id ON media_uploads(conversation_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_uploads_updated_at ON media_uploads(updated_at)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS media_downloads (
                    attachment_id TEXT NOT NULL PRIMARY KEY,
                    destination_path TEXT,
                    status TEXT NOT NULL,
                    bytes_total INTEGER NOT NULL,
                    bytes_downloaded INTEGER NOT NULL DEFAULT 0,
                    attempt_count INTEGER NOT NULL DEFAULT 0,
                    last_error TEXT,
                    updated_at INTEGER NOT NULL,
                    FOREIGN KEY(attachment_id) REFERENCES message_attachments(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_downloads_status ON media_downloads(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_downloads_updated_at ON media_downloads(updated_at)")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message_attachments ADD COLUMN thumbnail_local_path TEXT")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Legacy rows are deliberately assigned a zero UUID sentinel. They
                // must be re-enqueued under an authenticated account before reuse.
                db.execSQL("ALTER TABLE media_downloads ADD COLUMN account_id TEXT NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000'")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_downloads_account_id ON media_downloads(account_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_downloads_account_id_status_updated_at ON media_downloads(account_id,status,updated_at)")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS calls (
                    id TEXT NOT NULL PRIMARY KEY,
                    account_id TEXT NOT NULL,
                    conversation_id TEXT,
                    call_type TEXT NOT NULL,
                    call_scope TEXT NOT NULL,
                    initiated_by TEXT NOT NULL,
                    status TEXT NOT NULL,
                    started_at INTEGER,
                    answered_at INTEGER,
                    ended_at INTEGER,
                    ended_reason TEXT,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calls_conversation_id_created_at ON calls(conversation_id,created_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calls_account_id_created_at ON calls(account_id,created_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calls_initiated_by_created_at ON calls(initiated_by,created_at)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS call_participants (
                    id TEXT NOT NULL PRIMARY KEY,
                    call_id TEXT NOT NULL,
                    user_id TEXT NOT NULL,
                    participant_status TEXT NOT NULL,
                    joined_at INTEGER,
                    left_at INTEGER,
                    audio_enabled INTEGER NOT NULL,
                    video_enabled INTEGER NOT NULL,
                    connection_state TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY(call_id) REFERENCES calls(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_call_participants_call_id_participant_status ON call_participants(call_id,participant_status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_call_participants_user_id_participant_status_created_at ON call_participants(user_id,participant_status,created_at)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_call_participants_call_id_user_id ON call_participants(call_id,user_id)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS call_events (
                    id TEXT NOT NULL PRIMARY KEY,
                    call_id TEXT NOT NULL,
                    actor_id TEXT,
                    event_type TEXT NOT NULL,
                    metadata_json TEXT NOT NULL DEFAULT '{}',
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY(call_id) REFERENCES calls(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_call_events_call_id_created_at ON call_events(call_id,created_at)")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS message_outbox (
                    outboxId TEXT NOT NULL PRIMARY KEY,
                    message_id TEXT NOT NULL,
                    account_id TEXT NOT NULL,
                    status TEXT NOT NULL,
                    attempt_count INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_message_outbox_account_id_status_created_at ON message_outbox(account_id,status,created_at)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_message_outbox_message_id ON message_outbox(message_id)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS legacy_message_outbox_quarantine (
                    message_id TEXT NOT NULL PRIMARY KEY,
                    quarantined_at INTEGER NOT NULL,
                    reason TEXT NOT NULL
                )""")
                // Legacy pending rows have no trustworthy account owner. Stop global replay
                // and preserve their IDs for explicit user-directed recovery.
                db.execSQL("""INSERT OR IGNORE INTO legacy_message_outbox_quarantine(message_id,quarantined_at,reason)
                    SELECT id, CAST(strftime('%s','now') AS INTEGER) * 1000,
                    'legacy_pending_without_verified_account_owner'
                    FROM messages WHERE status IN ('Pending','Sending') AND message_type='text'""")
                db.execSQL("UPDATE messages SET status='Failed' WHERE status IN ('Pending','Sending') AND message_type='text'")
            }
        }
        @Volatile private var instance: TapChatDatabase? = null
        fun getInstance(context: Context): TapChatDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, TapChatDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .build().also { instance = it }
        }
    }
}
