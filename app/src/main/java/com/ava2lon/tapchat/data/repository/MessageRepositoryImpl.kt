package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.local.MessageLocalDataSource
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.repository.MessageRepository
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class MessageRepositoryImpl(private val local: MessageLocalDataSource) : MessageRepository {
    override fun getMessages(conversationId: String): Flow<List<MessageModel>> {
        return try {
            local.getMessages(UUID.fromString(conversationId))
        } catch (e: IllegalArgumentException) {
            kotlinx.coroutines.flow.flow { emit(emptyList()) }
        }
    }

    override suspend fun sendMessage(conversationId: String, body: String) {
        // Phase 1: local persistence only; actual send is Phase 2 (Supabase).
        try {
            val id = UUID.fromString(conversationId)
            local.insert(
                com.ava2lon.tapchat.database.Message(
                    id = java.util.UUID.randomUUID(),
                    conversation_id = id,
                    sender_id = id, // placeholder; replaced with real user id in Phase 2
                    direction = "Sent",
                    status = "Sent",
                    body = body
                )
            )
        } catch (e: IllegalArgumentException) {
            // Invalid conversation id; message not persisted.
        }
    }
}
