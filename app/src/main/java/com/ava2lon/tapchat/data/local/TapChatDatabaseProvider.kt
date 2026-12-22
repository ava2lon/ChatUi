package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.room.Room

/**
 * Process-wide Room database provider.
 *
 * Room remains the local source of truth; repositories should observe DAO flows
 * rather than maintaining a second in-memory copy of persisted chat state.
 */
object TapChatDatabaseProvider {
    @Volatile
    private var instance: TapChatDatabase? = null

    fun get(context: Context): TapChatDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                TapChatDatabase::class.java,
                "tapchat.db"
            )
                .addMigrations(
                    TapChatDatabase.MIGRATION_1_2,
                    TapChatDatabase.MIGRATION_2_3,
                    TapChatDatabase.MIGRATION_3_4,
                    TapChatDatabase.MIGRATION_4_5,
                    TapChatDatabase.MIGRATION_5_6
                )
                .build()
                .also { instance = it }
        }
}
