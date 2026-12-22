package com.ava2lon.tapchat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations WHERE accountId = :accountId ORDER BY updatedAt DESC")
    fun observeConversations(accountId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeMessages(accountId: String, conversationId: String): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND syncState = 'PENDING' ORDER BY createdAt ASC LIMIT :limit")
    suspend fun pendingMessages(accountId: String, limit: Int = 100): List<MessageEntity>

    @Query("UPDATE messages SET syncState = :state WHERE accountId = :accountId AND id = :messageId")
    suspend fun updateSyncState(accountId: String, messageId: String, state: String)

    @Query("DELETE FROM messages WHERE accountId = :accountId AND conversationId = :conversationId")
    suspend fun clearLocalConversation(accountId: String, conversationId: String)
}