package com.ava2lon.tapchat.data

/** Single source of truth for MIME-to-extension mapping used by local staging and remote uploads. */
internal fun attachmentExtensionForMime(mimeType: String): String = when (mimeType) {
    "image/jpeg" -> "jpg"
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "video/mp4" -> "mp4"
    "video/quicktime" -> "mov"
    "video/webm" -> "webm"
    "audio/mpeg" -> "mp3"
    "audio/mp4" -> "m4a"
    "audio/aac" -> "aac"
    "audio/ogg" -> "ogg"
    "audio/wav" -> "wav"
    "audio/webm" -> "webm"
    "application/pdf" -> "pdf"
    "text/plain" -> "txt"
    "application/msword" -> "doc"
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
    "application/vnd.ms-excel" -> "xls"
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
    "application/vnd.ms-powerpoint" -> "ppt"
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
    "application/zip" -> "zip"
    else -> throw IllegalArgumentException("Unsupported MIME type.")
}
