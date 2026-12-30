package com.ava2lon.tapchat.media.data.remote

import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class MediaUploadReservationRequest(
    val operationId: UUID,
    val conversationId: UUID,
    val messageId: UUID,
    val attachmentId: UUID,
    val type: AttachmentType,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int?,
    val height: Int?,
    val durationMs: Long?,
    val checksumSha256: String?,
    val thumbnailSizeBytes: Long?,
    val waveform: List<Float>
)

data class MediaUploadReservation(
    val storagePath: String,
    val thumbnailStoragePath: String?,
    val isFinalized: Boolean
)


data class MediaObjectCleanupJob(
    val id: UUID,
    val bucketId: String,
    val objectPath: String,
    val attemptCount: Int
)

data class MediaMessageFinalization(
    val conversationId: UUID,
    val messageId: UUID,
    val clientMessageId: UUID,
    val caption: String,
    val messageType: String,
    val replyToMessageId: UUID? = null,
    val forwardedFromMessageId: UUID? = null,
    val attachmentIds: List<UUID>
)

interface MediaRemoteDataSource {
    suspend fun currentUserId(): UUID?
    suspend fun fetchAttachments(messageIds: List<UUID>): List<com.ava2lon.tapchat.media.domain.model.MediaAttachment>
    suspend fun reserveUpload(request: MediaUploadReservationRequest): MediaUploadReservation
    fun upload(
        attachmentId: UUID,
        storagePath: String,
        file: File
    ): Flow<MediaTransferProgress>
    suspend fun uploadThumbnail(storagePath: String, file: File)
    suspend fun downloadThumbnail(storagePath: String, destination: File): Long
    suspend fun finalizeMessage(request: MediaMessageFinalization)
    suspend fun claimMediaObjectCleanup(limit: Int = 20): List<MediaObjectCleanupJob>
    suspend fun deleteQueuedMediaObject(job: MediaObjectCleanupJob): Boolean
    suspend fun retryMediaObjectCleanup(job: MediaObjectCleanupJob, error: String?)
    suspend fun cancelUpload(operationId: UUID, storagePath: String?)
    fun download(
        attachmentId: UUID,
        storagePath: String,
        destination: File,
        expectedBytes: Long
    ): Flow<MediaTransferProgress>
}
