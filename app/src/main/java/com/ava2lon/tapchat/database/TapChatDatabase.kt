package com.ava2lon.tapchat.database
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Conversation::class, ConversationParticipant::class, Message::class, UserProfile::class, AttachmentMetadata::class],
    version = 2,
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
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN username TEXT")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN avatar_path TEXT")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN about TEXT")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN last_seen_at INTEGER")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN is_online INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profiles ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
                // Private phone numbers now live only in the protected Supabase schema.
                db.execSQL("UPDATE user_profiles SET phone_number = '' WHERE phone_number IS NOT NULL")
            }
        }
        @Volatile private var instance: TapChatDatabase? = null
        fun getInstance(context: Context): TapChatDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, TapChatDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}
