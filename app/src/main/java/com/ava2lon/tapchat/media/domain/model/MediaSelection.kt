package com.ava2lon.tapchat.media.domain.model

data class MediaSelection(
    val sourceUri: String,
    val displayName: String,
    val declaredMimeType: String?,
    val sizeBytes: Long,
    val requestedType: AttachmentType? = null,
    val waveform: List<Float> = emptyList()
)

data class ProcessedMedia(
    val localPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val thumbnailLocalPath: String? = null,
    val checksumSha256: String
)

data class MediaValidationResult(
    val accepted: Boolean,
    val normalizedMimeType: String?,
    val attachmentType: AttachmentType?,
    val reason: String? = null
)
