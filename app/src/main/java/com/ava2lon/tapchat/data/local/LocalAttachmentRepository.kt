package com.ava2lon.tapchat.data.local

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

/**
 * Copies a picker stream into app-private storage before queuing it.
 * WorkManager never depends on a temporary content:// permission or URI.
 */
class LocalAttachmentRepository(private val dao: ChatDao) {
    companion object {
        const val MAX_ATTACHMENT_BYTES = 50L * 1024L * 1024L
        private val allowedMimeTypes = setOf(
            "image/jpeg", "image/png", "image/webp", "image/gif",
            "video/mp4", "video/quicktime", "video/webm",
            "audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/webm",
            "application/pdf", "text/plain", "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/zip"
        )
    }

    private fun extensionForMime(mimeType: String): String = when (mimeType) {
        "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; "image/gif" -> "gif"
        "video/mp4" -> "mp4"; "video/quicktime" -> "mov"; "video/webm" -> "webm"
        "audio/mpeg" -> "mp3"; "audio/mp4" -> "m4a"; "audio/aac" -> "aac"; "audio/ogg" -> "ogg"
        "audio/wav" -> "wav"; "audio/webm" -> "webm"
        "application/pdf" -> "pdf"; "text/plain" -> "txt"; "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.ms-excel" -> "xls"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "application/vnd.ms-powerpoint" -> "ppt"
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
        "application/zip" -> "zip"
        else -> throw IllegalArgumentException("Unsupported MIME type.")
    }

    suspend fun queueFromStream(
        context: Context,
        accountId: String,
        conversationId: String,
        senderId: String,
        displayName: String,
        mimeType: String,
        input: InputStream,
        declaredSize: Long? = null,
        caption: String = ""
    ): MessageEntity {
        require(accountId.isNotBlank() && senderId == accountId) { "A matching signed-in sender is required." }
        require(conversationId.isNotBlank())
        require(mimeType in allowedMimeTypes) { "This file type is not supported." }
        require(declaredSize == null || declaredSize in 1..MAX_ATTACHMENT_BYTES) {
            "Attachments must be between 1 byte and 50 MB."
        }
        val safeName = displayName.substringAfterLast('/').substringAfterLast('\\')
            .filter { it.code >= 0x20 && it.code != 0x7f }.trim().take(255)
        require(safeName.isNotBlank()) { "Invalid attachment filename." }

        val messageId = UUID.randomUUID().toString()
        val accountDir = File(context.filesDir, "tapchat/attachments/$accountId/$conversationId")
        require(accountDir.mkdirs() || accountDir.isDirectory) { "Unable to prepare private attachment storage." }
        val stagedFile = File(accountDir, "$messageId.${extensionForMime(mimeType)}")
        var total = 0L
        var messagePersisted = false
        try {
            input.use { source ->
                FileOutputStream(stagedFile).use { destination ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_ATTACHMENT_BYTES) { "Attachment exceeds the 50 MB limit." }
                        destination.write(buffer, 0, count)
                    }
                    destination.fd.sync()
                }
            }
            require(total > 0L) { "The selected attachment is empty." }
            require(declaredSize == null || declaredSize == total) {
                "The selected file changed while it was being copied. Please select it again."
            }

            val messageType = when {
                mimeType.startsWith("image/") -> "image"
                mimeType.startsWith("video/") -> "video"
                mimeType.startsWith("audio/") -> "audio"
                else -> "document"
            }
            val now = System.currentTimeMillis()
            val message = MessageEntity(
                id = messageId,
                clientMessageId = messageId,
                accountId = accountId,
                conversationId = conversationId,
                senderId = senderId,
                body = caption.trim().ifBlank { safeName },
                createdAt = now,
                syncState = "ATTACHMENT_PENDING",
                messageType = messageType,
                localAttachmentPath = stagedFile.absolutePath,
                storagePath = "$conversationId/$accountId/$messageId.${extensionForMime(mimeType)}",
                fileName = safeName,
                mimeType = mimeType,
                sizeBytes = total,
                attachmentState = "PENDING"
            )
            dao.insertMessageAndRefreshConversation(message)
            messagePersisted = true
            MessageWorkScheduler.enqueueAttachmentOutbox(context)
            return message
        } catch (error: Exception) {
            if (!messagePersisted) stagedFile.delete()
            throw error
        }
    }
}
