package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import java.util.UUID

@Dao
interface ConversationParticipantDao {
    @Query("SELECT * FROM conversation_participants WHERE conversation_id = :conversationId LIMIT 1000")
    suspend fun getParticipants(conversationId: UUID): List<ConversationParticipant>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(participants: List<ConversationParticipant>)

    @Query("UPDATE conversation_participants SET is_active = 0 WHERE user_id = :accountId AND is_active = 1")
    suspend fun deactivateAllForAccount(accountId: UUID)

    @Query("""
        UPDATE conversation_participants SET is_active = 0
        WHERE user_id = :accountId AND is_active = 1 AND conversation_id NOT IN (:activeConversationIds)
    """)
    suspend fun deactivateMissingForAccount(accountId: UUID, activeConversationIds: List<UUID>)

    @Query("""
        UPDATE conversation_participants SET is_active = 1
        WHERE user_id = :accountId AND conversation_id IN (:activeConversationIds)
    """)
    suspend fun activateForAccount(accountId: UUID, activeConversationIds: List<UUID>)

    @Query("""
        UPDATE conversation_participants
        SET last_read_at = :lastReadAt
        WHERE user_id = :accountId AND conversation_id = :conversationId AND is_active = 1
    """)
    suspend fun updateLastReadAt(accountId: UUID, conversationId: UUID, lastReadAt: Long?)

    @Transaction
    suspend fun reconcileAccountMembership(accountId: UUID, activeConversationIds: List<UUID>, now: Long) {
        if (activeConversationIds.isEmpty()) {
            deactivateAllForAccount(accountId)
            return
        }
        deactivateMissingForAccount(accountId, activeConversationIds)
        insertAll(activeConversationIds.map { id ->
            ConversationParticipant(
                conversation_id = id,
                user_id = accountId,
                joined_at = now,
                role = "member",
                isActive = true
            )
        })
        activateForAccount(accountId, activeConversationIds)
    }
}
