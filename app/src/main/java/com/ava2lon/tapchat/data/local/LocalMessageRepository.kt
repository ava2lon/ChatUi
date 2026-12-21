package com.ava2lon.tapchat.data.local

import java.util.UUID

class LocalMessageRepository(private val dao: ChatDao) {
    suspend fun queueOutgoingMessage(conversationId: String, senderId: String, body: String): MessageEntity {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val message = MessageEntity(
            id = id,
            clientMessageId = id,
            conversationId = conversationId,
            senderId = senderId,
            body = body,
            createdAt = now,
            syncState = "PENDING"
        )
        dao.insertMessage(message)
        return message
    }
}
