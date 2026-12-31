package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("""
        SELECT c.* FROM conversations c
        INNER JOIN conversation_participants p ON p.conversation_id = c.id
        WHERE p.user_id = :accountId AND p.is_active = 1
        ORDER BY c.updated_at DESC LIMIT 1000
    """)
    fun getAllForAccount(accountId: java.util.UUID): Flow<List<Conversation>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: java.util.UUID): Conversation?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conversation: Conversation)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(conversations: List<Conversation>)

    @Query("UPDATE conversations SET title = :title, description = :description, avatarUrl = :avatarUrl, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateGroupMetadata(id: java.util.UUID, title: String, description: String?, avatarUrl: String?, updatedAt: Long)

    @Query("UPDATE conversations SET updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTimestamp(id: java.util.UUID, updatedAt: Long)
}
