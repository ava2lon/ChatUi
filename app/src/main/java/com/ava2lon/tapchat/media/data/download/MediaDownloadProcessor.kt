package com.ava2lon.tapchat.media.data.download

import android.content.Context
import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaDownloadEntity
import com.ava2lon.tapchat.database.MediaTransferDao
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import com.ava2lon.tapchat.media.domain.repository.MediaProcessingRepository
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class MediaDownloadProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val attachments: MediaAttachmentDao,
    private val transfers: MediaTransferDao,
    private val remote: MediaRemoteDataSource,
    private val processing: MediaProcessingRepository,
    private val mediaRepository: MediaRepository,
    private val cacheManager: MediaCacheManager
) {
    suspend fun process(attachmentId: UUID, expectedAccountId: UUID) {
        val accountId = remote.currentUserId()
            ?: throw CancellationException("Media download paused until an account is signed in.")
        if (accountId != expectedAccountId) throw CancellationException("Download belongs to a different signed-in account.")
        val attachment = attachments.getById(attachmentId) ?: return
        val storagePath = attachment.storage_path ?: error("Attachment is not registered on the server.")
        require(attachment.size_bytes in 1..MAX_MEDIA_BYTES) { "Invalid attachment download size." }
        val directory = File(File(context.filesDir, "media/cache"), accountId.toString()).apply { mkdirs() }
        val extension = attachment.file_name.substringAfterLast('.', "bin")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .take(8)
            .ifBlank { "bin" }
        val destination = File(directory, "$attachmentId.$extension")
        val partial = File(directory, "$attachmentId.$extension.part")
        val thumbnailDestination = attachment.thumbnail_storage_path?.let { File(directory, "$attachmentId.thumb.jpg") }
        val thumbnailPartial = thumbnailDestination?.let { File(it.absolutePath + ".part") }
        val now = System.currentTimeMillis()
        transfers.upsertDownload(
            MediaDownloadEntity(
                attachment_id = attachmentId,
                account_id = accountId,
                destination_path = destination.absolutePath,
                status = MediaTransferState.DOWNLOADING.name,
                bytes_total = attachment.size_bytes,
                bytes_downloaded = 0L,
                updated_at = now
            )
        )
        var lastPersisted = 0L
        try {
            remote.download(attachmentId, storagePath, partial, attachment.size_bytes).collect { progress ->
                if (progress.state != MediaTransferState.DOWNLOADING ||
                    progress.transferredBytes - lastPersisted >= PROGRESS_PERSIST_INTERVAL_BYTES
                ) {
                    transfers.updateDownload(
                        attachmentId = attachmentId,
                        accountId = accountId,
                        // Keep the durable row DOWNLOADING until checksum validation
                        // and the .part -> final-file rename both complete below. Marking
                        // AVAILABLE from the remote flow here can strand a missing final
                        // file if the process dies between the event and the rename.
                        status = MediaTransferState.DOWNLOADING.name,
                        bytesDownloaded = progress.transferredBytes,
                        updatedAt = System.currentTimeMillis(),
                        destinationPath = destination.absolutePath
                    )
                    lastPersisted = progress.transferredBytes
                }
            }
            if (!attachment.checksum_sha256.isNullOrBlank()) {
                val actual = processing.sha256(partial.absolutePath)
                check(actual.equals(attachment.checksum_sha256, ignoreCase = true)) {
                    "Downloaded media failed checksum verification."
                }
            }
            destination.delete()
            check(partial.renameTo(destination)) { "Unable to finalize downloaded media file." }
            if (attachment.thumbnail_storage_path != null && thumbnailDestination != null && thumbnailPartial != null) {
                remote.downloadThumbnail(attachment.thumbnail_storage_path, thumbnailPartial)
                thumbnailDestination.delete()
                check(thumbnailPartial.renameTo(thumbnailDestination)) { "Unable to finalize downloaded video thumbnail." }
            }
            // Persist usable attachment paths before publishing the durable AVAILABLE
            // transfer state. If the process dies between these writes, recovery sees
            // DOWNLOADING and safely retries; it can never observe AVAILABLE with a
            // stale/null attachment path.
            if (remote.currentUserId() != accountId) {
                throw CancellationException("Signed-in account changed during media download.")
            }
            mediaRepository.markAttachmentAvailable(attachmentId, destination.absolutePath, thumbnailDestination?.absolutePath)
            transfers.updateDownload(
                attachmentId = attachmentId,
                accountId = accountId,
                status = MediaTransferState.AVAILABLE.name,
                bytesDownloaded = attachment.size_bytes,
                updatedAt = System.currentTimeMillis(),
                destinationPath = destination.absolutePath
            )
            cacheManager.evictIfNeeded(attachmentId)
        } catch (cancelled: CancellationException) {
            partial.delete()
            thumbnailPartial?.delete()
            destination.delete()
            thumbnailDestination?.delete()
            throw cancelled
        } catch (error: Throwable) {
            partial.delete()
            thumbnailPartial?.delete()
            destination.delete()
            thumbnailDestination?.delete()
            // A transport error caused by logout/account replacement must not mark
            // the shared attachment or the next account's transfer as permanently failed.
            if (remote.currentUserId() != accountId) {
                val cancelled = CancellationException("Signed-in account changed during media download.")
                cancelled.initCause(error)
                throw cancelled
            }
            // If a failure occurs after the attachment path was persisted (for
            // example, cache bookkeeping fails), never leave Room pointing at a
            // file that this failure path has just deleted.
            attachments.clearDownloadedFile(attachmentId)
            attachments.updateTransferState(
                attachmentId,
                MediaTransferState.FAILED.name,
                attachment.storage_path,
                error.message?.take(300)
            )
            transfers.updateDownload(
                attachmentId = attachmentId,
                accountId = accountId,
                status = MediaTransferState.FAILED.name,
                bytesDownloaded = 0L,
                updatedAt = System.currentTimeMillis(),
                error = error.message?.take(300),
                destinationPath = destination.absolutePath
            )
            throw error
        }
    }

    suspend fun recoverInterruptedDownloads() {
        val accountId = remote.currentUserId() ?: return
        val cutoff = System.currentTimeMillis() - RECOVERY_STALE_AGE_MS
        // Filter in SQL before LIMIT so another account's pending rows cannot
        // consume the recovery batch or be resumed under the current session.
        transfers.getRecoverableDownloads(cutoff, accountId).forEach { row ->
            if (remote.currentUserId() != accountId) return
            process(row.attachment_id, accountId)
        }
    }

    suspend fun markFailed(attachmentId: UUID, expectedAccountId: UUID, reason: String) {
        val accountId = remote.currentUserId() ?: return
        if (accountId != expectedAccountId) return
        val row = transfers.getDownload(attachmentId) ?: return
        if (row.account_id != expectedAccountId) return
        transfers.updateDownload(
            attachmentId,
            expectedAccountId,
            MediaTransferState.FAILED.name,
            row.bytes_downloaded,
            System.currentTimeMillis(),
            reason.take(300),
            row.destination_path
        )
    }

    private companion object {
        const val MAX_MEDIA_BYTES = 50L * 1024L * 1024L
        const val PROGRESS_PERSIST_INTERVAL_BYTES = 512L * 1024L
        const val RECOVERY_STALE_AGE_MS = 60L * 60L * 1000L
    }
}
