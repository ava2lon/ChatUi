package com.ava2lon.tapchat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [ConversationEntity::class, MessageEntity::class], version = 1, exportSchema = true)
abstract class TapChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
}
