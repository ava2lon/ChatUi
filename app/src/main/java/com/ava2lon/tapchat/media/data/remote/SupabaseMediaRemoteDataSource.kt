package com.ava2lon.tapchat.media.data.remote

import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaAttachment
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.storage.downloadAuthenticatedAsFlow
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import io.ktor.utils.io.jvm.javaio.copyTo
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.datetime.Instant

@Singleton
class SupabaseMediaRemoteDataSource @Inject constructor(
    private val clientProvider: SupabaseClientProvider
) : MediaRemoteDataSource {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun fetchAttachments(messageIds: List<UUID>): List<MediaAttachment> {
        if (messageIds.isEmpty()) return emptyList()
        val ids = messageIds.distinct().take(100).map(UUID::toString)
        val rows = client().postgrest.from("message_attachments").select {
            filter { isIn("message_id", ids) }
        }.decodeList<MediaAttachmentDto>()
        return rows.map { row ->
            MediaAttachment(
                id = UUID.fromString(row.id),
                messageId = UUID.fromString(row.messageId),
                conversationId = UUID.fromString(row.conversationId),
                uploaderId = UUID.fromString(row.uploaderId),
                type = AttachmentType.valueOf(row.attachmentType),
                storagePath = row.storagePath,
                originalFilename = row.originalFilename,
                mimeType = row.mimeType,
                fileSizeBytes = row.fileSizeBytes,
                width = row.width,
                height = row.height,
                durationMs = row.durationMs,
                thumbnailStoragePath = row.thumbnailStoragePath,
                checksumSha256 = row.checksumSha256,
                waveform = row.waveform,
                localPath = null,
                transferState = MediaTransferState.SENT,
                createdAtEpochMs = Instant.parse(row.createdAt).toEpochMilliseconds()
            )
        }
    }

    override suspend fun reserveUpload(request: MediaUploadReservationRequest): MediaUploadReservation {
        val result = client().postgrest.rpc(
            "create_media_upload",
            buildJsonObject {
                put("p_operation_id", request.operationId.toString())
                put("p_conversation_id", request.conversationId.toString())
                put("p_message_id", request.messageId.toString())
                put("p_attachment_id", request.attachmentId.toString())
                put("p_attachment_type", request.type.name)
                put("p_original_filename", request.filename)
                put("p_mime_type", request.mimeType)
                put("p_file_size_bytes", request.sizeBytes)
                put("p_width", request.width)
                put("p_height", request.height)
                put("p_duration_ms", request.durationMs)
                put("p_checksum_sha256", request.checksumSha256)
                put("p_thumbnail_size_bytes", request.thumbnailSizeBytes)
                put("p_waveform", JsonArray(request.waveform.take(80).map { JsonPrimitive(it.coerceIn(0f, 1f)) }))
            }
        ).decodeList<MediaUploadReservationDto>()
        val reservation = result.singleOrNull()
            ?: error("Supabase did not return a valid media upload reservation.")
        return MediaUploadReservation(
            storagePath = reservation.storagePath,
            thumbnailStoragePath = reservation.thumbnailStoragePath,
            isFinalized = reservation.uploadStatus == "finalized"
        )
    }

    override fun upload(
        attachmentId: UUID,
        storagePath: String,
        file: File
    ): Flow<MediaTransferProgress> = channelFlow {
        require(file.isFile && file.length() > 0L) { "Staged media file is missing or empty." }
        val total = file.length()
        val bucket = client().storage.from(CHAT_ATTACHMENTS_BUCKET)
        val upload = bucket.resumable.createOrContinueUpload(
            channel = { offset ->
                val input = file.inputStream()
                skipFully(input, offset)
                input.toByteReadChannel(Dispatchers.IO)
            },
            source = file.canonicalPath,
            size = total,
            path = storagePath
        )
        val observer = launch {
            upload.stateFlow.collect { progress ->
                val sent = (progress.progress * total).toLong().coerceIn(0L, total)
                trySend(
                    MediaTransferProgress(
                        attachmentId = attachmentId,
                        transferredBytes = sent,
                        totalBytes = total,
                        state = if (progress.isDone) MediaTransferState.UPLOADED else MediaTransferState.UPLOADING
                    )
                )
            }
        }
        try {
            upload.startOrResumeUploading()
            val finalState = upload.stateFlow.value
            check(finalState.isDone) { "Storage upload ended before remote completion." }
            send(MediaTransferProgress(attachmentId, total, total, MediaTransferState.UPLOADED))
        } catch (cancelled: CancellationException) {
            runCatching { upload.pause() }
            throw cancelled
        } finally {
            observer.cancel()
        }
    }

    override suspend fun uploadThumbnail(storagePath: String, file: File) {
        require(file.isFile && file.length() in 1..MAX_THUMBNAIL_BYTES) {
            "Video thumbnail is missing or exceeds its size limit."
        }
        val bucket = client().storage.from(CHAT_ATTACHMENTS_BUCKET)
        val upload = bucket.resumable.createOrContinueUpload(
            channel = { offset ->
                val input = file.inputStream()
                skipFully(input, offset)
                input.toByteReadChannel(Dispatchers.IO)
            },
            source = file.canonicalPath,
            size = file.length(),
            path = storagePath
        )
        try {
            upload.startOrResumeUploading()
            check(upload.stateFlow.value.isDone) { "Thumbnail upload ended before remote completion." }
        } catch (cancelled: CancellationException) {
            runCatching { upload.pause() }
            throw cancelled
        }
    }

    override suspend fun downloadThumbnail(storagePath: String, destination: File): Long {
        destination.parentFile?.mkdirs()
        destination.delete()
        downloadToFile(storagePath, destination)
        check(destination.isFile) { "Thumbnail download did not complete." }
        val size = destination.length()
        check(size in 1..MAX_THUMBNAIL_BYTES) { "Downloaded thumbnail failed size verification." }
        return size
    }

    private suspend fun downloadToFile(storagePath: String, destination: File): Long = coroutineScope {
        val channel = ByteChannel(autoFlush = true)
        val downloadJob = launch {
            try {
                client().storage.from(CHAT_ATTACHMENTS_BUCKET)
                    .downloadAuthenticatedAsFlow(storagePath, channel)
                    .collect { /* channel carries the authenticated response bytes */ }
            } finally {
                channel.close()
            }
        }
        try {
            val copied = withContext(Dispatchers.IO) {
                destination.outputStream().use { output -> channel.copyTo(output) }
            }
            downloadJob.join()
            copied
        } catch (error: Exception) {
            downloadJob.cancel()
            throw error
        }
    }

    override suspend fun finalizeMessage(request: MediaMessageFinalization) {
        val rows = client().postgrest.rpc(
            "finalize_media_message",
            buildJsonObject {
                put("p_conversation_id", request.conversationId.toString())
                put("p_message_id", request.messageId.toString())
                put("p_client_message_id", request.clientMessageId.toString())
                put("p_caption", request.caption)
                put("p_message_type", request.messageType)
                put("p_reply_to_message_id", request.replyToMessageId?.toString())
                put("p_forwarded_from_message_id", request.forwardedFromMessageId?.toString())
                put("p_attachment_ids", kotlinx.serialization.json.JsonArray(
                    request.attachmentIds.map { kotlinx.serialization.json.JsonPrimitive(it.toString()) }
                ))
            }
        ).decodeList<FinalizedMediaMessageDto>()
        check(rows.singleOrNull()?.id == request.messageId.toString()) {
            "Media message was not finalized by the server."
        }
    }

    override suspend fun claimMediaObjectCleanup(limit: Int): List<MediaObjectCleanupJob> {
        require(limit in 1..50) { "Invalid media cleanup batch size." }
        return client().postgrest.rpc(
            "claim_media_object_cleanup",
            buildJsonObject { put("p_limit", limit) }
        ).decodeList<MediaObjectCleanupJobDto>().map { row ->
            require(row.bucketId == CHAT_ATTACHMENTS_BUCKET) { "Unexpected cleanup bucket." }
            require(row.objectPath.isNotBlank() && !row.objectPath.startsWith("/") &&
                !row.objectPath.contains("..") && !row.objectPath.contains('\\')) {
                "Invalid queued Storage object path."
            }
            MediaObjectCleanupJob(
                id = UUID.fromString(row.cleanupId),
                bucketId = row.bucketId,
                objectPath = row.objectPath,
                attemptCount = row.attemptCount
            )
        }
    }

    override suspend fun deleteQueuedMediaObject(job: MediaObjectCleanupJob): Boolean {
        require(job.bucketId == CHAT_ATTACHMENTS_BUCKET) { "Unexpected cleanup bucket." }
        require(job.objectPath.isNotBlank() && !job.objectPath.startsWith("/") &&
            !job.objectPath.contains("..") && !job.objectPath.contains('\\')) {
            "Invalid queued Storage object path."
        }

        val client = client()
        var storageError: Exception? = null
        try {
            client.storage.from(job.bucketId).delete(job.objectPath)
        } catch (error: Exception) {
            // Do not infer success from a 404 or other Storage error. The
            // acknowledgement RPC independently checks storage.objects and
            // removes the queue row only when the object is actually absent.
            storageError = error
        }

        val acknowledged = client.postgrest.rpc(
            "complete_media_object_cleanup",
            buildJsonObject { put("p_cleanup_id", job.id.toString()) }
        ).decodeAs<Boolean>()
        if (acknowledged) return true
        if (storageError != null) throw storageError
        return false
    }

    override suspend fun retryMediaObjectCleanup(job: MediaObjectCleanupJob, error: String?) {
        client().postgrest.rpc(
            "retry_media_object_cleanup",
            buildJsonObject {
                put("p_cleanup_id", job.id.toString())
                put("p_error", error?.take(500))
            }
        ).decodeAs<Boolean>()
    }

    override suspend fun cancelUpload(operationId: UUID, storagePath: String?) {
        val client = client()
        val cancelled = client.postgrest.rpc(
            "cancel_media_upload",
            buildJsonObject { put("p_operation_id", operationId.toString()) }
        ).decodeList<MediaUploadCancellationDto>()
        val reservation = cancelled.singleOrNull()
        val paths = listOfNotNull(reservation?.storagePath ?: storagePath, reservation?.thumbnailStoragePath)
            .filter(String::isNotBlank)
            .distinct()
        paths.forEach { path -> runCatching { client.storage.from(CHAT_ATTACHMENTS_BUCKET).delete(path) } }
    }

    override fun download(
        attachmentId: UUID,
        storagePath: String,
        destination: File,
        expectedBytes: Long
    ): Flow<MediaTransferProgress> = flow {
        require(expectedBytes in 1..MAX_DOWNLOAD_BYTES) { "Invalid media download size." }
        destination.parentFile?.mkdirs()
        destination.delete()
        emit(MediaTransferProgress(attachmentId, 0L, expectedBytes, MediaTransferState.DOWNLOADING))
        val copied = downloadToFile(storagePath, destination)
        check(copied == expectedBytes && destination.isFile && destination.length() == expectedBytes) {
            "Downloaded media failed size verification."
        }
        emit(MediaTransferProgress(attachmentId, expectedBytes, expectedBytes, MediaTransferState.AVAILABLE))
    }

    override suspend fun currentUserId(): UUID? = clientProvider.client?.auth?.currentSessionOrNull()?.user?.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    private fun skipFully(input: java.io.InputStream, byteCount: Long) {
        var remaining = byteCount
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else if (input.read() == -1) {
                throw java.io.EOFException("Staged media file ended before the resumable upload offset.")
            } else {
                remaining--
            }
        }
    }

    private fun client() = clientProvider.client ?: throw BackendUnavailableException()

    @Serializable
    private data class MediaAttachmentDto(
        val id: String,
        @SerialName("message_id") val messageId: String,
        @SerialName("conversation_id") val conversationId: String,
        @SerialName("uploader_id") val uploaderId: String,
        @SerialName("attachment_type") val attachmentType: String,
        @SerialName("storage_path") val storagePath: String,
        @SerialName("original_filename") val originalFilename: String,
        @SerialName("mime_type") val mimeType: String,
        @SerialName("file_size_bytes") val fileSizeBytes: Long,
        val width: Int? = null,
        val height: Int? = null,
        @SerialName("duration_ms") val durationMs: Long? = null,
        @SerialName("thumbnail_storage_path") val thumbnailStoragePath: String? = null,
        @SerialName("checksum_sha256") val checksumSha256: String? = null,
        val waveform: List<Float> = emptyList(),
        @SerialName("created_at") val createdAt: String
    )

    @Serializable
    private data class MediaUploadReservationDto(
        @SerialName("attachment_id") val attachmentId: String,
        @SerialName("storage_path") val storagePath: String,
        @SerialName("thumbnail_storage_path") val thumbnailStoragePath: String? = null,
        @SerialName("upload_status") val uploadStatus: String,
        @SerialName("expires_at") val expiresAt: String
    )

    @Serializable
    private data class MediaObjectCleanupJobDto(
        @SerialName("cleanup_id") val cleanupId: String,
        @SerialName("bucket_id") val bucketId: String,
        @SerialName("object_path") val objectPath: String,
        @SerialName("attempt_count") val attemptCount: Int
    )

    @Serializable
    private data class MediaUploadCancellationDto(
        @SerialName("storage_path") val storagePath: String,
        @SerialName("thumbnail_storage_path") val thumbnailStoragePath: String? = null
    )

    @Serializable
    private data class FinalizedMediaMessageDto(
        val id: String,
        @SerialName("message_type") val messageType: String
    )

    private companion object {
        const val CHAT_ATTACHMENTS_BUCKET = "chat-attachments"
        const val MAX_DOWNLOAD_BYTES = 50L * 1024L * 1024L
        const val MAX_THUMBNAIL_BYTES = 2L * 1024L * 1024L
    }
}
