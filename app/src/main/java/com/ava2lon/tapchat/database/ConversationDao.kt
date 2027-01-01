package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface ConversationDao {
    @Query("""
        SELECT c.* FROM conversations c
        INNER JOIN conversation_participants cp ON cp.conversation_id = c.id
        WHERE cp.user_id = :accountId AND cp.is_active = 1
        ORDER BY c.updated_at DESC LIMIT 1000
    """)
    fun getForAccount(accountId: UUID): Flow<List<Conversation>>

    @Query("""
        SELECT c.* FROM conversations c
        INNER JOIN conversation_participants cp ON cp.conversation_id = c.id
        WHERE c.id = :id AND cp.user_id = :accountId AND cp.is_active = 1
        LIMIT 1
    """)
    suspend fun getByIdForAccount(id: UUID, accountId: UUID): Conversation?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conversation: Conversation)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(conversations: List<Conversation>)

    @Query("""
        UPDATE conversations
        SET title = :title,
            isGroup = :isGroup,
            updated_at = :updatedAt,
            unread_count = :unreadCount
        WHERE id = :id
    """)
    suspend fun updateRemoteSummary(
        id: UUID,
        title: String?,
        isGroup: Boolean,
        updatedAt: Long,
        unreadCount: Int
    )

    @Query("UPDATE conversations SET title = :title, description = :description, avatarUrl = :avatarUrl, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateGroupMetadata(id: UUID, title: String, description: String?, avatarUrl: String?, updatedAt: Long)

    @Query("UPDATE conversations SET updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTimestamp(id: UUID, updatedAt: Long)
}
