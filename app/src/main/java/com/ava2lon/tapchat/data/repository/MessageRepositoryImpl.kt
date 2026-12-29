package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.local.MessageLocalDataSource
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.repository.MessageRepository
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class MessageRepositoryImpl(
    private val local: MessageLocalDataSource
) : MessageRepository {
    override fun getMessages(conversationId: String): Flow<List<MessageModel>> =
        runCatching { UUID.fromString(conversationId) }
            .fold(
                onSuccess = local::getMessages,
                onFailure = { flowOf(emptyList()) }
            )

    override suspend fun sendMessage(conversationId: String, body: String) {
        throw UnsupportedOperationException(
            "Message sending is not available in Phase 1; no message was sent."
        )
    }
}
