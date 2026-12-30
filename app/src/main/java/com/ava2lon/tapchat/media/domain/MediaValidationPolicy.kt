package com.ava2lon.tapchat.media.domain

import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.model.MediaValidationResult
import java.util.Locale

/**
 * Client-side preflight only. Supabase bucket limits and database RPC validation remain
 * authoritative because content type and byte counts supplied by Android are untrusted.
 */
object MediaValidationPolicy {
    const val MAX_IMAGE_BYTES = 10L * 1024L * 1024L
    const val MAX_VOICE_BYTES = 16L * 1024L * 1024L
    const val MAX_AUDIO_BYTES = 50L * 1024L * 1024L
    const val MAX_VIDEO_BYTES = 50L * 1024L * 1024L
    const val MAX_DOCUMENT_BYTES = 50L * 1024L * 1024L
    const val MAX_ATTACHMENTS_PER_MESSAGE = 10

    private val imageTypes = setOf("image/jpeg", "image/png", "image/webp", "image/gif")
    private val videoTypes = setOf("video/mp4", "video/quicktime", "video/webm")
    private val audioTypes = setOf("audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/webm")
    private val documentTypes = setOf(
        "application/pdf", "text/plain", "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/zip"
    )

    fun validate(selection: MediaSelection, detectedMimeType: String?): MediaValidationResult =
        validateInternal(selection, detectedMimeType, allowVoice = false, sourceImage = false)

    fun validateSource(selection: MediaSelection, detectedMimeType: String?): MediaValidationResult =
        validateInternal(selection, detectedMimeType, allowVoice = false, sourceImage = true)

    fun validateVoice(selection: MediaSelection, detectedMimeType: String?): MediaValidationResult =
        validateInternal(selection, detectedMimeType, allowVoice = true, sourceImage = false)

    private fun validateInternal(
        selection: MediaSelection,
        detectedMimeType: String?,
        allowVoice: Boolean,
        sourceImage: Boolean
    ): MediaValidationResult {
        if (selection.sizeBytes <= 0L) return rejected("Empty files are not supported.")
        val mime = (detectedMimeType ?: selection.declaredMimeType)
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return rejected("Unable to determine the file type.")

        val (type, maxBytes) = when (mime) {
            in imageTypes -> AttachmentType.IMAGE to if (sourceImage) MAX_DOCUMENT_BYTES else MAX_IMAGE_BYTES
            in videoTypes -> AttachmentType.VIDEO to MAX_VIDEO_BYTES
            in audioTypes -> (if (allowVoice) AttachmentType.VOICE to MAX_VOICE_BYTES else AttachmentType.AUDIO to MAX_AUDIO_BYTES)
            in documentTypes -> AttachmentType.DOCUMENT to MAX_DOCUMENT_BYTES
            else -> return rejected("This file type is not supported.")
        }
        if (selection.sizeBytes > maxBytes) return rejected("File exceeds the allowed size for this type.")
        if (selection.displayName.isBlank() || selection.displayName.length > 255) {
            return rejected("Invalid filename.")
        }
        if (selection.displayName.any { it == '/' || it == '\\' || it.code < 0x20 }) {
            return rejected("Filename contains unsupported characters.")
        }
        return MediaValidationResult(accepted = true, normalizedMimeType = mime, attachmentType = type)
    }

    private fun rejected(reason: String) =
        MediaValidationResult(accepted = false, normalizedMimeType = null, attachmentType = null, reason = reason)
}
