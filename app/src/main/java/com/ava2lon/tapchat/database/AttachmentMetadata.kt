package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "message_attachments",
    indices = [
        Index("message_id"),
        Index(value = ["conversation_id", "created_at"]),
        Index(value = ["storage_path"], unique = true)
    ],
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
    @ColumnInfo(name = "message_id") val message_id: UUID,
    @ColumnInfo(name = "file_name") val file_name: String,
    @ColumnInfo(name = "mime_type") val mime_type: String,
    @ColumnInfo(name = "size_bytes") val size_bytes: Long,
    @ColumnInfo(name = "local_path") val local_path: String? = null,
    @ColumnInfo(name = "created_at") val created_at: Long = 0,
    @ColumnInfo(name = "conversation_id", defaultValue = "'00000000-0000-0000-0000-000000000000'") val conversation_id: UUID = UUID(0L, 0L),
    @ColumnInfo(name = "uploader_id", defaultValue = "'00000000-0000-0000-0000-000000000000'") val uploader_id: UUID = UUID(0L, 0L),
    @ColumnInfo(name = "attachment_type", defaultValue = "'DOCUMENT'") val attachment_type: String = "DOCUMENT",
    @ColumnInfo(name = "storage_path") val storage_path: String? = null,
    @ColumnInfo(name = "width") val width: Int? = null,
    @ColumnInfo(name = "height") val height: Int? = null,
    @ColumnInfo(name = "duration_ms") val duration_ms: Long? = null,
    @ColumnInfo(name = "thumbnail_storage_path") val thumbnail_storage_path: String? = null,
    @ColumnInfo(name = "thumbnail_local_path") val thumbnail_local_path: String? = null,
    @ColumnInfo(name = "checksum_sha256") val checksum_sha256: String? = null,
    @ColumnInfo(name = "waveform_json", defaultValue = "'[]'") val waveform_json: String = "[]",
    @ColumnInfo(name = "transfer_state", defaultValue = "'AVAILABLE'") val transfer_state: String = "AVAILABLE",
    @ColumnInfo(name = "error_message") val error_message: String? = null
)

typealias MessageAttachmentEntity = AttachmentMetadata
