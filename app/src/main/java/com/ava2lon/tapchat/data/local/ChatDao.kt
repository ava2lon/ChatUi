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

    @Query("SELECT * FROM conversations WHERE accountId = :accountId ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getConversations(accountId: String, limit: Int = 100): List<ConversationEntity>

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
                updatedAt = maxOf(conversation.updatedAt, existing?.updatedAt ?: 0L),
                lastMessagePreview = conversation.lastMessagePreview ?: existing?.lastMessagePreview,
                lastSyncedAt = conversation.lastSyncedAt ?: existing?.lastSyncedAt,
                lastSyncedMessageId = conversation.lastSyncedMessageId ?: existing?.lastSyncedMessageId
            )
        )
    }

    @Query("""
        UPDATE conversations
        SET lastSyncedAt = :createdAt,
            lastSyncedMessageId = :messageId
        WHERE accountId = :accountId
          AND id = :conversationId
          AND (
              lastSyncedAt IS NULL
              OR :createdAt > lastSyncedAt
              OR (:createdAt = lastSyncedAt AND :messageId > COALESCE(lastSyncedMessageId, ''))
          )
    """)
    suspend fun advanceConversationSyncCursor(
        accountId: String,
        conversationId: String,
        createdAt: Long,
        messageId: String
    )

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

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND attachmentState IN ('PENDING', 'UPLOADING') ORDER BY createdAt ASC LIMIT :limit")
    suspend fun pendingAttachments(accountId: String, limit: Int = 5): List<MessageEntity>

    @Query("UPDATE messages SET syncState = :state, attachmentState = :attachmentState, uploadProgress = :progress WHERE accountId = :accountId AND id = :messageId")
    suspend fun updateAttachmentState(accountId: String, messageId: String, state: String, attachmentState: String, progress: Int = 0)

    @Query("UPDATE messages SET syncState = CASE WHEN syncState = 'CANCEL_REQUESTED' THEN syncState ELSE 'ATTACHMENT_PENDING' END, attachmentState = 'UPLOADING', uploadProgress = :progress WHERE accountId = :accountId AND id = :messageId")
    suspend fun updateAttachmentProgress(accountId: String, messageId: String, progress: Int)

    @Query("UPDATE messages SET syncState = 'CANCEL_REQUESTED' WHERE accountId = :accountId AND id = :messageId AND attachmentState = 'UPLOADING'")
    suspend fun requestAttachmentCancel(accountId: String, messageId: String)

    @Query("SELECT syncState FROM messages WHERE accountId = :accountId AND id = :messageId LIMIT 1")
    suspend fun getMessageSyncState(accountId: String, messageId: String): String?

    @Query("UPDATE messages SET syncState = :state WHERE accountId = :accountId AND id = :messageId")
    suspend fun updateSyncState(accountId: String, messageId: String, state: String)

    @Query("DELETE FROM messages WHERE accountId = :accountId AND conversationId = :conversationId")
    suspend fun clearLocalConversation(accountId: String, conversationId: String)
}
