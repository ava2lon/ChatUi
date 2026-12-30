package com.ava2lon.tapchat.media.data.upload

import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaTransferDao
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.media.data.remote.MediaMessageFinalization
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.data.remote.MediaUploadReservation
import com.ava2lon.tapchat.media.data.remote.MediaUploadReservationRequest
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class MediaUploadProcessor @Inject constructor(
    private val messages: MessageDao,
    private val attachments: MediaAttachmentDao,
    private val transfers: MediaTransferDao,
    private val remote: MediaRemoteDataSource,
    private val mediaRepository: MediaRepository,
    private val messageRepository: MessageRepository
) {
    suspend fun processMessage(messageId: UUID, expectedAccountId: UUID) {
        if (remote.currentUserId() != expectedAccountId) throw CancellationException("Upload belongs to a different signed-in account.")
        val message = messages.getById(messageId)
        if (message == null) {
            // A deleted message can leave local transfer rows behind. Only the
            // owning account may cancel its reservations from this shared Room DB.
            transfers.getUploadsForMessage(messageId).forEach { operation ->
                val attachment = attachments.getById(operation.attachment_id)
                if (attachment?.uploader_id == expectedAccountId) {
                    remote.cancelUpload(operation.operation_id, operation.storage_path)
                }
            }
            return
        }
        require(message.message_type in setOf("image", "video", "audio", "voice", "document")) {
            "Message is not a media message."
        }
        val operations = transfers.getUploadsForMessage(messageId)
        require(operations.isNotEmpty()) { "Media message has no staged attachments." }
        // Room is shared across sessions. Never let a WorkManager job created by
        // account A reserve/upload/finalize while account B is currently signed in.
        requireCurrentAccountOwns(operations.map { it.attachment_id }, expectedAccountId)
        messageRepository.updateMediaMessageStatus(messageId, "Sending")

        val attachmentIds = ArrayList<UUID>(operations.size)
        for (operation in operations) {
            ensureUploadActive(messageId, operation.operation_id, expectedAccountId)
            val attachment = attachments.getById(operation.attachment_id)
                ?: error("Staged attachment metadata is missing.")
            val thumbnailFile = attachment.thumbnail_local_path?.let(::File)
            val thumbnailSize = thumbnailFile?.let { file ->
                check(file.isFile && file.length() in 1..MAX_THUMBNAIL_BYTES) {
                    "Staged video thumbnail is missing or invalid."
                }
                file.length()
            }
            val reservation = remote.reserveUpload(
                MediaUploadReservationRequest(
                    operationId = operation.operation_id,
                    conversationId = operation.conversation_id,
                    messageId = operation.message_id,
                    attachmentId = operation.attachment_id,
                    type = AttachmentType.valueOf(attachment.attachment_type),
                    filename = attachment.file_name,
                    mimeType = attachment.mime_type,
                    sizeBytes = attachment.size_bytes,
                    width = attachment.width,
                    height = attachment.height,
                    durationMs = attachment.duration_ms,
                    checksumSha256 = attachment.checksum_sha256,
                    thumbnailSizeBytes = thumbnailSize,
                    waveform = attachment.waveform_json.removePrefix("[").removeSuffix("]").split(",").mapNotNull { it.trim().toFloatOrNull() }.filter { it in 0f..1f }.take(80)
                )
            )
            ensureUploadActive(messageId, operation.operation_id, expectedAccountId)
            val storagePath = reservation.storagePath
            attachments.updateStoragePaths(attachment.id, storagePath, reservation.thumbnailStoragePath)
            transfers.updateUpload(
                operation.operation_id,
                operation.status,
                operation.bytes_uploaded,
                System.currentTimeMillis(),
                storagePath = storagePath
            )

            if (operation.status != MediaTransferState.UPLOADED.name &&
                operation.status != MediaTransferState.SENT.name &&
                !reservation.isFinalized
            ) {
                val localPath = operation.staged_path ?: attachment.local_path
                    ?: error("Staged media file path is missing.")
                val file = File(localPath)
                check(file.isFile && file.length() == operation.bytes_total) {
                    "Staged media file is missing or changed after selection."
                }
                transfers.updateUpload(
                    operation.operation_id,
                    MediaTransferState.UPLOADING.name,
                    operation.bytes_uploaded,
                    System.currentTimeMillis(),
                    storagePath = storagePath
                )
                attachments.updateTransferState(
                    attachment.id,
                    MediaTransferState.UPLOADING.name,
                    storagePath
                )
                var lastPersisted = operation.bytes_uploaded
                try {
                    remote.upload(attachment.id, storagePath, file).collect { progress ->
                        if (remote.currentUserId() != expectedAccountId) {
                            throw CancellationException("Signed-in account changed during media upload.")
                        }
                        val stateChanged = progress.state != MediaTransferState.UPLOADING
                        if (stateChanged || progress.transferredBytes - lastPersisted >= PROGRESS_PERSIST_INTERVAL_BYTES) {
                            transfers.updateUpload(
                                operation.operation_id,
                                progress.state.name,
                                progress.transferredBytes,
                                System.currentTimeMillis(),
                                storagePath = storagePath
                            )
                            attachments.updateTransferState(attachment.id, progress.state.name, storagePath)
                            lastPersisted = progress.transferredBytes
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (!error.isStorageObjectAlreadyExists()) throw error
                    // A previous process may have completed the object upload before it was able
                    // to persist UPLOADED locally. Finalization below performs authoritative
                    // object existence and byte-size verification before registering metadata.
                }
                transfers.updateUpload(
                    operation.operation_id,
                    MediaTransferState.UPLOADED.name,
                    operation.bytes_total,
                    System.currentTimeMillis(),
                    storagePath = storagePath
                )
                attachments.updateTransferState(attachment.id, MediaTransferState.UPLOADED.name, storagePath)
            }
                ensureUploadActive(messageId, operation.operation_id, expectedAccountId)
                val thumbnailStoragePath = reservation.thumbnailStoragePath
                if (!reservation.isFinalized && thumbnailStoragePath != null) {
                    val file = thumbnailFile
                        ?: error("Reserved video thumbnail has no staged local file.")
                    try {
                        remote.uploadThumbnail(thumbnailStoragePath, file)
                    } catch (error: Exception) {
                        if (!error.isStorageObjectAlreadyExists()) throw error
                    }
                }
            attachmentIds += attachment.id
        }

        operations.forEach { ensureUploadActive(messageId, it.operation_id, expectedAccountId) }
        if (messages.getById(messageId) == null) {
            operations.forEach { remote.cancelUpload(it.operation_id, it.storage_path) }
            return
        }
        if (remote.currentUserId() != expectedAccountId) {
            throw CancellationException("Signed-in account changed before media finalization.")
        }
        remote.finalizeMessage(
            MediaMessageFinalization(
                conversationId = message.conversation_id,
                messageId = message.id,
                clientMessageId = message.clientMessageId ?: message.id,
                caption = message.body,
                messageType = message.message_type,
                replyToMessageId = message.replyToId,
                forwardedFromMessageId = message.forwardedFromMessageId,
                attachmentIds = attachmentIds
            )
        )
        if (remote.currentUserId() != expectedAccountId) {
            throw CancellationException("Signed-in account changed after media finalization.")
        }
        attachmentIds.forEach { id ->
            val path = attachments.getById(id)?.storage_path ?: error("Registered attachment path is missing.")
            mediaRepository.markAttachmentSent(id, path)
        }
        messageRepository.updateMediaMessageStatus(messageId, "Sent")
    }

    suspend fun recoverInterruptedUploads() {
        val currentUserId = remote.currentUserId() ?: return
        val cutoff = System.currentTimeMillis() - RECOVERY_STALE_AGE_MS
        transfers.getRecoverableUploads(cutoff, currentUserId)
            .map { it.message_id }
            .distinct()
            .forEach { messageId ->
                val operations = transfers.getUploadsForMessage(messageId)
                val resumable = operations.isNotEmpty() && operations.all {
                    it.status in setOf(
                        MediaTransferState.QUEUED.name,
                        MediaTransferState.UPLOADING.name,
                        MediaTransferState.UPLOADED.name
                    ) && attachments.getById(it.attachment_id)?.uploader_id == currentUserId
                }
                // Jobs owned by another account remain untouched until that account
                // signs in; the current account must not mutate their local state.
                if (resumable) processMessage(messageId, currentUserId)
            }
    }

    suspend fun cleanupStaleUploads() {
        // The server reservation expires after 24 hours. Use local inactivity rather
        // than creation time so an actively progressing upload is never selected.
        val cutoff = System.currentTimeMillis() - STALE_UPLOAD_AGE_MS
        val currentUserId = remote.currentUserId() ?: return
        transfers.getStaleUploads(cutoff, currentUserId).forEach { operation ->
            // Local metadata can outlive a login. Only the owning session may cancel
            // this reservation; server-side expiry sweep handles missing/offline owners.
            val attachment = attachments.getById(operation.attachment_id) ?: return@forEach
            if (attachment.uploader_id != currentUserId) return@forEach
            remote.cancelUpload(operation.operation_id, operation.storage_path)
        }
    }

    suspend fun isOwnedByCurrentAccount(messageId: UUID): Boolean {
        val currentUserId = remote.currentUserId() ?: return false
        return isOwnedByAccount(messageId, currentUserId)
    }

    private suspend fun isOwnedByAccount(messageId: UUID, accountId: UUID): Boolean {
        val operations = transfers.getUploadsForMessage(messageId)
        return operations.isNotEmpty() && operations.all { operation ->
            attachments.getById(operation.attachment_id)?.uploader_id == accountId
        }
    }

    suspend fun markFailed(messageId: UUID, expectedAccountId: UUID, reason: String) {
        if (remote.currentUserId() != expectedAccountId || !isOwnedByAccount(messageId, expectedAccountId)) return
        // A permanent failure must not leave a live reservation or an orphaned
        // partially uploaded object. Cancellation is idempotent on the server;
        // cleanup is best-effort here so the original failure remains visible.
        transfers.getUploadsForMessage(messageId).forEach { operation ->
            runCatching {
                remote.cancelUpload(operation.operation_id, operation.storage_path)
            }
            transfers.updateUpload(
                operation.operation_id,
                MediaTransferState.FAILED.name,
                operation.bytes_uploaded,
                System.currentTimeMillis(),
                error = reason.take(300)
            )
            mediaRepository.markAttachmentFailed(operation.attachment_id, reason)
        }
        messageRepository.updateMediaMessageStatus(messageId, "Failed")
    }

    private suspend fun requireCurrentAccountOwns(attachmentIds: List<UUID>, expectedAccountId: UUID) {
        val currentUserId = remote.currentUserId() ?: throw MediaUploadSessionUnavailableException()
        if (currentUserId != expectedAccountId) throw MediaUploadAccountMismatchException()
        for (attachmentId in attachmentIds) {
            val attachment = attachments.getById(attachmentId)
                ?: throw CancellationException("Media attachment no longer exists.")
            if (attachment.uploader_id != currentUserId) {
                throw MediaUploadAccountMismatchException()
            }
        }
    }

    private suspend fun ensureUploadActive(messageId: UUID, operationId: UUID, expectedAccountId: UUID) {
        val operation = transfers.getUpload(operationId)
        if (operation == null || operation.status == MediaTransferState.CANCELLED.name ||
            messages.getById(messageId) == null
        ) {
            throw CancellationException("Media upload was cancelled because its message was deleted.")
        }
        requireCurrentAccountOwns(listOf(operation.attachment_id), expectedAccountId)
    }

    private fun Exception.isStorageObjectAlreadyExists(): Boolean {
        val text = (message ?: "").lowercase()
        return text.contains("already exists") || text.contains("409") || text.contains("resource exists")
    }

    private companion object {
        const val PROGRESS_PERSIST_INTERVAL_BYTES = 512L * 1024L
        const val STALE_UPLOAD_AGE_MS = 24L * 60L * 60L * 1000L
        const val RECOVERY_STALE_AGE_MS = 60L * 60L * 1000L
        const val MAX_THUMBNAIL_BYTES = 2L * 1024L * 1024L
    }
}


/** Work is paused, not failed, when the currently signed-in account cannot own it. */
class MediaUploadSessionUnavailableException : Exception("Media upload is waiting for the owning account session.")

class MediaUploadAccountMismatchException : Exception("Media upload belongs to a different signed-in account.")
