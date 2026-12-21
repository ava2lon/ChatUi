package com.ava2lon.tapchat.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String?,
    val kind: String,
    val updatedAt: Long,
    val lastMessagePreview: String? = null
)

@Entity(
    tableName = "messages",
    indices = [Index(value = ["conversationId", "createdAt"]), Index(value = ["syncState", "createdAt"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val senderId: String,
    val body: String,
    val createdAt: Long,
    val editedAt: Long? = null,
    val deletedAt: Long? = null,
    val syncState: String = "PENDING",
    val clientMessageId: String = id
)
