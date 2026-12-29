package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["conversation_id", "created_at"]),
        Index("sender_id"),
        Index(value = ["sender_id", "client_message_id"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(entity = Conversation::class, parentColumns = ["id"], childColumns = ["conversation_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = UserProfile::class, parentColumns = ["user_id"], childColumns = ["sender_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class Message(
    @PrimaryKey val id: UUID,
    val conversation_id: UUID,
    val sender_id: UUID,
    val direction: String,
    val status: String,
    val body: String,
    val attachment_id: UUID? = null,
    val created_at: Long = 0,
    @ColumnInfo(name = "client_message_id") val clientMessageId: UUID? = null,
    @ColumnInfo(name = "reply_to_id") val replyToId: UUID? = null,
    @ColumnInfo(name = "forwarded_from_message_id") val forwardedFromMessageId: UUID? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long? = null,
    @ColumnInfo(name = "edited_at") val editedAt: Long? = null,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "metadata_json") val metadataJson: String = "{}"
)
