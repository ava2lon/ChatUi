package com.ava2lon.tapchat.media.domain.model

import java.util.UUID

enum class AttachmentType { IMAGE, VIDEO, AUDIO, VOICE, DOCUMENT }

enum class MediaTransferState {
    LOCAL, QUEUED, UPLOADING, UPLOADED, SENT, DOWNLOADING, AVAILABLE, FAILED, CANCELLED
}

data class MediaAttachment(
    val id: UUID,
    val messageId: UUID,
    val conversationId: UUID,
    val uploaderId: UUID,
    val type: AttachmentType,
    val storagePath: String?,
    val originalFilename: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val thumbnailStoragePath: String? = null,
    val thumbnailLocalPath: String? = null,
    val checksumSha256: String? = null,
    val waveform: List<Float> = emptyList(),
    val localPath: String? = null,
    val transferState: MediaTransferState = MediaTransferState.LOCAL,
    val createdAtEpochMs: Long = 0L
)

data class MediaTransferProgress(
    val attachmentId: UUID,
    val transferredBytes: Long,
    val totalBytes: Long,
    val state: MediaTransferState
) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else (transferredBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

enum class AutomaticDownloadPolicy { WIFI_ONLY, WIFI_AND_MOBILE, NEVER }

data class MediaDownloadPreferences(
    val policy: AutomaticDownloadPolicy = AutomaticDownloadPolicy.WIFI_ONLY,
    val autoDownloadImages: Boolean = true,
    val autoDownloadVideos: Boolean = false,
    val autoDownloadAudio: Boolean = true,
    val autoDownloadDocuments: Boolean = false,
    val largeFileThresholdBytes: Long = 10L * 1024L * 1024L
)
