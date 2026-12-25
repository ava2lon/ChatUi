package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class ConversationRepositoryImpl(
    private val local: ConversationLocalDataSource
) : ConversationRepository {
    override fun getConversations(): Flow<List<ConversationSummary>> =
        local.getConversations()

    override fun getConversation(conversationId: String): Flow<ConversationSummary?> {
        return try {
            val id = UUID.fromString(conversationId)
            // Emit a single snapshot; future phases can observe live updates.
            kotlinx.coroutines.flow.flow {
                emit(local.getConversation(id)?.let { c ->
                    ConversationSummary(
                        conversationId = c.id,
                        title = c.title ?: "Conversation",
                        avatarUrl = c.avatarUrl,
                        lastMessagePreview = null,
                        lastMessageAt = c.updatedAt,
                        unreadCount = 0,
                        isGroup = c.isGroup
                    )
                })
            }
        } catch (e: IllegalArgumentException) {
            kotlinx.coroutines.flow.flow { emit(null) }
        }
    }

    override suspend fun markAsRead(conversationId: String) {
        // No-op in Phase 1; read-receipt tracking is a Phase 2 feature.
    }
}
