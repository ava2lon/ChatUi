package com.ava2lon.tapchat.data.local

import com.ava2lon.tapchat.database.Message
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.model.MessageDirection
import com.ava2lon.tapchat.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class MessageLocalDataSource(private val messageDao: MessageDao) {
    fun getMessages(conversationId: UUID): Flow<List<MessageModel>> {
        return messageDao.getForConversation(conversationId).map { messages ->
            messages.map { m ->
                MessageModel(
                    messageId = m.id,
                    conversationId = m.conversation_id,
                    senderId = m.sender_id,
                    direction = when (m.direction) { "Sent" -> MessageDirection.Sent; else -> MessageDirection.Received },
                    status = when (m.status) {
                        "Sending" -> MessageStatus.Sending
                        "Sent" -> MessageStatus.Sent
                        "Delivered" -> MessageStatus.Delivered
                        "Read" -> MessageStatus.Read
                        else -> MessageStatus.Failed
                    },
                    body = m.body,
                    createdAt = m.created_at,
                    attachmentId = m.attachment_id
                )
            }
        }
    }

    suspend fun insert(message: Message) = messageDao.insert(message)
}
