package com.ava2lon.tapchat.domain.repository

import com.ava2lon.tapchat.domain.model.ConversationSummary
import kotlinx.coroutines.flow.Flow

interface ConversationRepository {
    fun getConversations(): Flow<List<ConversationSummary>>
    fun getConversation(conversationId: String): Flow<ConversationSummary?>
    suspend fun markAsRead(conversationId: String)
}
