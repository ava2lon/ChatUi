package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.io.File
import java.io.FileInputStream
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Uploads private conversation attachments and creates their durable message record.
 * The bucket remains private; consumers must request a short-lived signed URL.
 */
internal fun normalizeUploadProgress(progress: Float): Int =
    (progress * 100f).toInt().coerceIn(0, 100)

class AttachmentRepository(private val client: SupabaseClient) {
    companion object {
        const val BUCKET = "chat-attachments"
        const val MAX_ATTACHMENT_BYTES = 50L * 1024L * 1024L
        const val SIGNED_URL_LIFETIME_MINUTES = 15
        private val allowedMimeTypes = setOf(
            "image/jpeg", "image/png", "image/webp", "image/gif",
            "video/mp4", "video/quicktime", "video/webm",
            "audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/webm",
            "application/pdf", "text/plain",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/zip"
        )
    }

    suspend fun uploadAndSend(
        conversationId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        messageType: String,
        caption: String = ""
    ): MessageDto {
        val accountId = client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Your TapChat session has expired.")
        require(conversationId.isNotBlank()) { "Conversation ID is required." }
        require(fileName.isNotBlank() && fileName.length <= 255) { "Invalid attachment filename." }
        require(mimeType in allowedMimeTypes) { "This file type is not supported." }
        require(messageType in setOf("image", "video", "audio", "document")) { "Invalid attachment type." }
        require(bytes.isNotEmpty() && bytes.size.toLong() <= MAX_ATTACHMENT_BYTES) {
            "Attachments must be between 1 byte and 50 MB."
        }

        val objectPath = "$conversationId/$accountId/${UUID.randomUUID()}"
        client.storage.from(BUCKET).upload(objectPath, bytes) {
            upsert = false
            contentType = ContentType.parse(mimeType)
        }

        if (shouldCancel()) throw CancellationException("Attachment upload cancelled by user.")
        val params = Json.encodeToJsonElement(
            SendAttachmentMessageParams.serializer(),
            SendAttachmentMessageParams(
                conversationId = conversationId,
                clientMessageId = UUID.randomUUID().toString(),
                body = caption.trim(),
                attachmentPath = objectPath,
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = bytes.size.toLong(),
                messageType = messageType
            )
        ).jsonObject

        return client.postgrest.rpc("send_attachment_message", params)
            .decodeList<MessageDto>().single()
    }

    /**
     * Uploads a staged private file using stable IDs from the Room outbox.
     * Repeating this call after a timeout overwrites the same private object and
     * invokes the same idempotency key, rather than creating duplicate messages.
     */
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

    suspend fun uploadFileAndSend(
        conversationId: String,
        clientMessageId: String,
        storagePath: String,
        fileName: String,
        mimeType: String,
        file: File,
        messageType: String,
        caption: String = "",
        onProgress: suspend (Int) -> Unit = {},
        shouldCancel: suspend () -> Boolean = { false }
    ): MessageDto {
        val accountId = client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Your TapChat session has expired.")
        require(UUID.fromString(conversationId).toString() == conversationId.lowercase())
        require(UUID.fromString(clientMessageId).toString() == clientMessageId.lowercase())
        require(storagePath == "$conversationId/$accountId/$clientMessageId.${extensionForMime(mimeType)}") {
            "Attachment storage path does not match its account and message IDs."
        }
        require(file.isFile && file.length() in 1..MAX_ATTACHMENT_BYTES) {
            "Staged attachment is missing or exceeds the 50 MB limit."
        }
        require(fileName.isNotBlank() && fileName.length <= 255)
        require(mimeType in allowedMimeTypes)
        require(messageType in setOf("image", "video", "audio", "document"))

        // Resumable uploads stream from disk, avoiding a 50 MB ByteArray allocation.
        // A retry can continue the existing upload; the RPC remains the authoritative
        // idempotency check if the object was uploaded before the previous attempt failed.
        try {
            val upload = client.storage.from(BUCKET).resumable.createOrContinueUpload(
                channel = { offset ->
                    FileInputStream(file).apply { channel.position(offset) }.toByteReadChannel()
                },
                source = storagePath,
                size = file.length(),
                path = storagePath
            )
            coroutineScope {
                val progressJob = launch {
                    upload.stateFlow.collect { state ->
                        onProgress(normalizeUploadProgress(state.progress))
                    }
                }
                try {
                    upload.startOrResumeUploading()
                    onProgress(100)
                } finally {
                    progressJob.cancelAndJoin()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The RPC below verifies whether an earlier attempt already stored this exact object.
        }
        val params = Json.encodeToJsonElement(
            SendAttachmentMessageParams.serializer(),
            SendAttachmentMessageParams(
                conversationId = conversationId,
                clientMessageId = clientMessageId,
                body = caption.trim(),
                attachmentPath = storagePath,
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = file.length(),
                messageType = messageType
            )
        ).jsonObject
        return client.postgrest.rpc("send_attachment_message", params)
            .decodeList<MessageDto>().single()
    }

    suspend fun createDownloadUrl(storagePath: String): String {
        require(storagePath.isNotBlank()) { "Attachment path is required." }
        client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Your TapChat session has expired.")
        val segments = storagePath.split('/')
        require(
            segments.size == 3 &&
                runCatching { UUID.fromString(segments[0]) }.isSuccess &&
                runCatching { UUID.fromString(segments[1]) }.isSuccess &&
                runCatching { UUID.fromString(segments[2].substringBeforeLast('.')) }.isSuccess &&
                segments[2].contains('.')
        ) { "Invalid conversation attachment path." }
        // Do not require the current user to be the uploader: every conversation
        // member may download another member's file. Storage RLS is authoritative.
        return client.storage.from(BUCKET).createSignedUrl(
            path = storagePath,
            expiresIn = SIGNED_URL_LIFETIME_MINUTES.minutes
        )
    }
}

@Serializable
private data class SendAttachmentMessageParams(
    @kotlinx.serialization.SerialName("p_conversation_id") val conversationId: String,
    @kotlinx.serialization.SerialName("p_client_message_id") val clientMessageId: String,
    @kotlinx.serialization.SerialName("p_body") val body: String,
    @kotlinx.serialization.SerialName("p_attachment_path") val attachmentPath: String,
    @kotlinx.serialization.SerialName("p_file_name") val fileName: String,
    @kotlinx.serialization.SerialName("p_mime_type") val mimeType: String,
    @kotlinx.serialization.SerialName("p_size_bytes") val sizeBytes: Long,
    @kotlinx.serialization.SerialName("p_message_type") val messageType: String
)
