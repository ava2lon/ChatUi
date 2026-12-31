package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ConversationParticipantDao {
    @Query("SELECT * FROM conversation_participants WHERE conversation_id = :conversationId LIMIT 1000")
    suspend fun getParticipants(conversationId: java.util.UUID): List<ConversationParticipant>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(participants: List<ConversationParticipant>)

    @Query("UPDATE conversation_participants SET is_active = 0 WHERE conversation_id = :conversationId AND user_id = :userId")
    suspend fun deactivate(conversationId: java.util.UUID, userId: java.util.UUID): Int
}
