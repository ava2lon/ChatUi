package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "media_uploads",
    indices = [Index("attachment_id"), Index("status"), Index("conversation_id"), Index("updated_at")],
    foreignKeys = [
        ForeignKey(
            entity = AttachmentMetadata::class,
            parentColumns = ["id"],
            childColumns = ["attachment_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class MediaUploadEntity(
    @PrimaryKey val operation_id: UUID,
    val attachment_id: UUID,
    val conversation_id: UUID,
    val message_id: UUID,
    val source_uri: String,
    val staged_path: String?,
    val storage_path: String?,
    val status: String,
    val bytes_total: Long,
    @ColumnInfo(defaultValue = "0") val bytes_uploaded: Long = 0L,
    @ColumnInfo(defaultValue = "0") val attempt_count: Int = 0,
    val last_error: String? = null,
    val created_at: Long,
    val updated_at: Long
)

@Entity(
    tableName = "media_downloads",
    indices = [Index("status"), Index("updated_at"), Index("account_id"), Index(value = ["account_id", "status", "updated_at"])],
    foreignKeys = [
        ForeignKey(
            entity = AttachmentMetadata::class,
            parentColumns = ["id"],
            childColumns = ["attachment_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class MediaDownloadEntity(
    @PrimaryKey val attachment_id: UUID,
    val account_id: UUID,
    val destination_path: String?,
    val status: String,
    val bytes_total: Long,
    @ColumnInfo(defaultValue = "0") val bytes_downloaded: Long = 0L,
    @ColumnInfo(defaultValue = "0") val attempt_count: Int = 0,
    val last_error: String? = null,
    val updated_at: Long
)
