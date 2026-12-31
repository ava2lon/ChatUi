package com.ava2lon.tapchat.data.local

import com.ava2lon.tapchat.database.Conversation
import com.ava2lon.tapchat.database.ConversationDao
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.database.ConversationParticipantDao
import com.ava2lon.tapchat.database.TapChatDatabase
import com.ava2lon.tapchat.domain.model.ConversationSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import java.util.UUID

class ConversationLocalDataSource(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val participantDao: ConversationParticipantDao
) {
    fun getConversations(accountId: UUID): Flow<List<ConversationSummary>> {
        return conversationDao.getAllForAccount(accountId).map { conversations ->
            conversations.map { c ->
                ConversationSummary(
                    conversationId = c.id,
                    title = c.title ?: "Conversation",
                    avatarUrl = c.avatarUrl,
                    lastMessagePreview = null,
                    lastMessageAt = c.updatedAt,
                    unreadCount = 0,
                    isGroup = c.isGroup,
                    description = c.description
                )
            }
        }
    }

    suspend fun getConversation(id: UUID): Conversation? = conversationDao.getById(id)
    suspend fun insert(conversation: Conversation) = conversationDao.insert(conversation)
    suspend fun updateGroupMetadata(id: UUID, title: String, description: String?, avatarUrl: String?) =
        conversationDao.updateGroupMetadata(id, title, description, avatarUrl, System.currentTimeMillis())
    suspend fun deactivateParticipant(conversationId: UUID, userId: UUID) =
        participantDao.deactivate(conversationId, userId)
}
