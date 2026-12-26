package com.ava2lon.tapchat.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "attachment_metadata",
    indices = [Index("message_id")],
    foreignKeys = [
        ForeignKey(
            entity = Message::class,
            parentColumns = ["id"],
            childColumns = ["message_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class AttachmentMetadata(
    @PrimaryKey val id: UUID,
    val message_id: UUID,
    val file_name: String,
    val mime_type: String,
    val size_bytes: Long,
    val local_path: String? = null,
    val created_at: Long = 0
)
