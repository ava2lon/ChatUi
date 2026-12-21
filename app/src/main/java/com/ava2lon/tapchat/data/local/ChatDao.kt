package com.ava2lon.tapchat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE syncState = 'PENDING' ORDER BY createdAt ASC LIMIT :limit")
    suspend fun pendingMessages(limit: Int = 100): List<MessageEntity>

    @Query("UPDATE messages SET syncState = :state WHERE id = :messageId")
    suspend fun updateSyncState(messageId: String, state: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun clearLocalConversation(conversationId: String)
}
