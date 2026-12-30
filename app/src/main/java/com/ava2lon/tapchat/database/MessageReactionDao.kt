package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface MessageReactionDao {
    @Query("SELECT * FROM message_reactions WHERE message_id = :messageId ORDER BY created_at ASC")
    fun observeForMessage(messageId: UUID): Flow<List<MessageReactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(reactions: List<MessageReactionEntity>)

    @Query("DELETE FROM message_reactions WHERE message_id = :messageId")
    suspend fun clearForMessage(messageId: UUID)
}
