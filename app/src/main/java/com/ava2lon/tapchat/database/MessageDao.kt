package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface MessageDao {
    @Query("""
        SELECT m.* FROM (
            SELECT msg.* FROM messages msg
            INNER JOIN conversation_participants cp ON cp.conversation_id = msg.conversation_id
            WHERE msg.conversation_id = :conversationId
              AND cp.user_id = :accountId AND cp.is_active = 1
            ORDER BY msg.created_at DESC, msg.id DESC LIMIT :limit
        ) m ORDER BY m.created_at ASC, m.id ASC
    """)
    fun getForConversation(conversationId: UUID, accountId: UUID, limit: Int = 100): Flow<List<Message>>

    @Query("""
        SELECT m.* FROM messages m
        INNER JOIN conversation_participants cp ON cp.conversation_id = m.conversation_id
        WHERE m.conversation_id = :conversationId
          AND cp.user_id = :accountId AND cp.is_active = 1
          AND (m.created_at < :cursorAt OR (m.created_at = :cursorAt AND m.id < :cursorId))
        ORDER BY m.created_at DESC, m.id DESC LIMIT :limit
    """)
    suspend fun getOlderThan(conversationId: UUID, accountId: UUID, cursorAt: Long, cursorId: UUID, limit: Int = 50): List<Message>

    @Query("SELECT conversation_id FROM messages WHERE id = :id LIMIT 1")
    suspend fun getConversationId(id: UUID): UUID?

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: UUID): Message?

    @Query("SELECT * FROM messages WHERE sender_id = :senderId AND client_message_id = :clientId LIMIT 1")
    suspend fun getByClientMessageId(senderId: UUID, clientId: UUID): Message?

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: UUID)

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<UUID>)

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: UUID, status: String)

    @Query("DELETE FROM messages WHERE sender_id = :senderId AND client_message_id = :clientId AND id <> :serverId")
    suspend fun deleteOptimisticDuplicate(senderId: UUID, clientId: UUID, serverId: UUID)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: Message)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<Message>)

    @Transaction
    suspend fun reconcile(senderId: UUID, clientId: UUID, serverMessage: Message) {
        deleteOptimisticDuplicate(senderId, clientId, serverMessage.id)
        insert(serverMessage)
    }
}
