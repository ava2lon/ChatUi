package com.ava2lon.tapchat.domain.model

import java.util.UUID

enum class MessageDirection { Sent, Received }
enum class MessageStatus { Pending, Sending, Sent, Delivered, Read, Failed }

data class MessageModel(
    val messageId: UUID,
    val conversationId: UUID,
    val senderId: UUID,
    val direction: MessageDirection,
    val status: MessageStatus,
    val body: String,
    val createdAt: Long = 0,
    val attachmentId: UUID? = null,
    val clientMessageId: UUID? = null,
    val replyToMessageId: UUID? = null,
    val forwardedFromMessageId: UUID? = null,
    val editedAt: Long? = null,
    val deletedAt: Long? = null,
    val messageType: String = "text"
)
