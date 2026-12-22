package com.ava2lon.tapchat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations WHERE accountId = :accountId ORDER BY updatedAt DESC")
    fun observeConversations(accountId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeMessages(accountId: String, conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM conversations WHERE accountId = :accountId AND id = :conversationId LIMIT 1")
    suspend fun getConversation(accountId: String, conversationId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Transaction
    suspend fun upsertConversationPreservingLocalPreview(conversation: ConversationEntity) {
        val existing = getConversation(conversation.accountId, conversation.id)
        upsertConversation(
            conversation.copy(
                lastMessagePreview = conversation.lastMessagePreview ?: existing?.lastMessagePreview
            )
        )
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("""
        UPDATE conversations
        SET lastMessagePreview = CASE
                WHEN :createdAt >= updatedAt THEN substr(:body, 1, 120)
                ELSE lastMessagePreview
            END,
            updatedAt = MAX(updatedAt, :createdAt)
        WHERE accountId = :accountId AND id = :conversationId
    """)
    suspend fun updateConversationPreview(
        accountId: String,
        conversationId: String,
        body: String,
        createdAt: Long
    )

    @Transaction
    suspend fun upsertMessageAndRefreshConversation(message: MessageEntity) {
        upsertMessage(message)
        updateConversationPreview(
            accountId = message.accountId,
            conversationId = message.conversationId,
            body = message.body,
            createdAt = message.createdAt
        )
    }

    @Transaction
    suspend fun insertMessageAndRefreshConversation(message: MessageEntity) {
        insertMessage(message)
        updateConversationPreview(
            accountId = message.accountId,
            conversationId = message.conversationId,
            body = message.body,
            createdAt = message.createdAt
        )
    }

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND syncState = 'PENDING' ORDER BY createdAt ASC LIMIT :limit")
    suspend fun pendingMessages(accountId: String, limit: Int = 100): List<MessageEntity>

    @Query("UPDATE messages SET syncState = :state WHERE accountId = :accountId AND id = :messageId")
    suspend fun updateSyncState(accountId: String, messageId: String, state: String)

    @Query("DELETE FROM messages WHERE accountId = :accountId AND conversationId = :conversationId")
    suspend fun clearLocalConversation(accountId: String, conversationId: String)
}
