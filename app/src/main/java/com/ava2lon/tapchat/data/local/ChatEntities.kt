package com.ava2lon.tapchat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "conversations",
    indices = [Index(value = ["accountId", "updatedAt"])]
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(defaultValue = "''") val accountId: String,
    val title: String?,
    val kind: String,
    val updatedAt: Long,
    val lastMessagePreview: String? = null,
    @ColumnInfo(defaultValue = "0") val unreadCount: Int = 0,
    val lastReadAt: Long? = null,
    val lastSyncedAt: Long? = null,
    val lastSyncedMessageId: String? = null
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["accountId", "conversationId", "createdAt"]),
        Index(value = ["accountId", "syncState", "createdAt"]),
        Index(value = ["accountId", "attachmentState", "createdAt"])
    ]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val senderId: String,
    @ColumnInfo(defaultValue = "''") val accountId: String,
    val body: String,
    val createdAt: Long,
    val editedAt: Long? = null,
    val deletedAt: Long? = null,
    val syncState: String = "PENDING",
    val clientMessageId: String = id,
    @ColumnInfo(defaultValue = "'text'") val messageType: String = "text",
    @ColumnInfo(defaultValue = "'{}'") val metadataJson: String = "{}",
    val localAttachmentPath: String? = null,
    val storagePath: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    @ColumnInfo(defaultValue = "'NONE'") val attachmentState: String = "NONE",
    @ColumnInfo(defaultValue = "0") val uploadProgress: Int = 0
)
