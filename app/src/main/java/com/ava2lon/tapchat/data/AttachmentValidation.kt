package com.ava2lon.tapchat.data

/** Single source of truth for supported attachment MIME types and their stable extensions. */
internal val attachmentExtensionsByMime = mapOf(
    "image/jpeg" to "jpg",
    "image/png" to "png",
    "image/webp" to "webp",
    "image/gif" to "gif",
    "video/mp4" to "mp4",
    "video/quicktime" to "mov",
    "video/webm" to "webm",
    "audio/mpeg" to "mp3",
    "audio/mp4" to "m4a",
    "audio/aac" to "aac",
    "audio/ogg" to "ogg",
    "audio/wav" to "wav",
    "audio/webm" to "webm",
    "application/pdf" to "pdf",
    "text/plain" to "txt",
    "application/msword" to "doc",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
    "application/vnd.ms-excel" to "xls",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
    "application/vnd.ms-powerpoint" to "ppt",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
    "application/zip" to "zip"
)

internal fun attachmentExtensionForMime(mimeType: String): String =
    attachmentExtensionsByMime[mimeType]
        ?: throw IllegalArgumentException("Unsupported MIME type.")

internal fun isSupportedAttachmentMimeType(mimeType: String): Boolean =
    mimeType in attachmentExtensionsByMime

/** Validates the exact account/conversation/message-scoped object key used by the outbox. */
internal fun isValidAttachmentStoragePath(
    conversationId: String,
    accountId: String,
    clientMessageId: String,
    mimeType: String,
    storagePath: String
): Boolean {
    val canonicalUuid = { value: String ->
        runCatching { java.util.UUID.fromString(value).toString() == value }.getOrDefault(false)
    }
    if (!canonicalUuid(conversationId) || !canonicalUuid(accountId) ||
        !canonicalUuid(clientMessageId) || !isSupportedAttachmentMimeType(mimeType)
    ) return false
    return storagePath == "$conversationId/$accountId/$clientMessageId.${attachmentExtensionForMime(mimeType)}"
}
