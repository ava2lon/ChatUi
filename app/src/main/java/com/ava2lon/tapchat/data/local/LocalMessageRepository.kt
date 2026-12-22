package com.ava2lon.tapchat.data.local

import java.util.UUID

class LocalMessageRepository(private val dao: ChatDao) {
    suspend fun queueOutgoingMessage(
        accountId: String,
        conversationId: String,
        senderId: String,
        body: String
    ): MessageEntity {
        require(accountId.isNotBlank()) { "An authenticated account is required to queue a message." }
        require(conversationId.isNotBlank()) { "Conversation ID must not be blank." }
        require(senderId.isNotBlank()) { "Sender ID must not be blank." }
        require(body.isNotBlank()) { "Message body must not be blank." }

        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val message = MessageEntity(
            id = id,
            clientMessageId = id,
            accountId = accountId,
            conversationId = conversationId,
            senderId = senderId,
            body = body,
            createdAt = now,
            syncState = "PENDING"
        )
        dao.insertMessageAndRefreshConversation(message)
        return message
    }
}