package com.ava2lon.tapchat.media.data.upload

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaTransferDao
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import com.ava2lon.tapchat.media.domain.repository.MediaUploadRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class MediaUploadRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val transfers: MediaTransferDao,
    private val attachments: MediaAttachmentDao,
    private val remote: MediaRemoteDataSource,
    private val mediaObjectCleanupScheduler: MediaObjectCleanupScheduler
) : MediaUploadRepository {
    private val workManager = WorkManager.getInstance(context)

    init {
        val cleanup = PeriodicWorkRequestBuilder<MediaUploadCleanupWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        workManager.enqueueUniquePeriodicWork(
            CLEANUP_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            cleanup
        )
    }

    override fun observeProgress(attachmentId: UUID): Flow<MediaTransferProgress> =
        transfers.observeUploadForAttachment(attachmentId).map { row ->
            if (row == null) {
                MediaTransferProgress(attachmentId, 0L, 0L, MediaTransferState.FAILED)
            } else {
                MediaTransferProgress(
                    attachmentId = attachmentId,
                    transferredBytes = row.bytes_uploaded,
                    totalBytes = row.bytes_total,
                    state = runCatching { MediaTransferState.valueOf(row.status) }
                        .getOrDefault(MediaTransferState.FAILED)
                )
            }
        }

    override suspend fun enqueue(attachmentId: UUID) {
        val accountId = remote.currentUserId() ?: return
        val operation = transfers.getUploadForAttachment(attachmentId) ?: return
        if (attachments.getById(attachmentId)?.uploader_id != accountId) return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<MediaUploadWorker>()
            .setInputData(Data.Builder().putString(KEY_MESSAGE_ID, operation.message_id.toString()).putString(KEY_ACCOUNT_ID, accountId.toString()).build())
            .setConstraints(constraints)
            .addTag(accountId.toString())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(workName(operation.message_id, accountId), ExistingWorkPolicy.KEEP, request)
    }

    override suspend fun cancel(attachmentId: UUID) {
        val selected = transfers.getUploadForAttachment(attachmentId) ?: return
        cancelMessage(selected.message_id)
    }

    override suspend fun cancelMessage(messageId: UUID) {
        val accountId = remote.currentUserId() ?: return
        val selected = transfers.getUploadsForMessage(messageId)
        if (selected.isEmpty() || selected.any { attachments.getById(it.attachment_id)?.uploader_id != accountId }) return
        // Persist the cancellation first. The worker checks this durable state before
        // reserving, uploading, and finalizing, so a racing worker cannot intentionally
        // advance a message after deletion has started.
        workManager.cancelUniqueWork(workName(messageId, accountId))
        val operations = transfers.getUploadsForMessage(messageId)
            .filter { it.status != MediaTransferState.SENT.name }
        operations.forEach { operation ->
            transfers.updateUpload(
                operation.operation_id,
                MediaTransferState.CANCELLED.name,
                operation.bytes_uploaded,
                System.currentTimeMillis(),
                error = "Cancelled by user."
            )
            attachments.updateTransferState(
                operation.attachment_id,
                MediaTransferState.CANCELLED.name,
                operation.storage_path,
                "Cancelled by user."
            )
        }
        // Remote cancellation is idempotent and best-effort. A periodic stale
        // reservation cleanup can retry if the device loses connectivity here.
        operations.forEach { operation ->
            runCatching { remote.cancelUpload(operation.operation_id, operation.storage_path) }
        }
    }

    private fun workName(messageId: UUID, accountId: UUID) = "$UNIQUE_WORK_PREFIX$accountId-$messageId"

    companion object {
        const val KEY_MESSAGE_ID = "message_id"
        const val KEY_ACCOUNT_ID = "account_id"
        private const val UNIQUE_WORK_PREFIX = "tapchat-media-upload-"
        private const val CLEANUP_WORK_NAME = "tapchat-media-upload-cleanup"
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaUploadWorkerEntryPoint {
    fun uploadProcessor(): MediaUploadProcessor
}

class MediaUploadWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val messageId = inputData.getString(MediaUploadRepositoryImpl.KEY_MESSAGE_ID)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: return Result.failure()
        val accountId = inputData.getString(MediaUploadRepositoryImpl.KEY_ACCOUNT_ID)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: return Result.success()
        val processor = EntryPointAccessors.fromApplication(
            applicationContext,
            MediaUploadWorkerEntryPoint::class.java
        ).uploadProcessor()
        return try {
            processor.processMessage(messageId, accountId)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: MediaUploadSessionUnavailableException) {
            // Keep the durable Room operation queued until its owner signs in again.
            Result.success()
        } catch (_: MediaUploadAccountMismatchException) {
            // Do not mutate or fail another account's local message state.
            Result.success()
        } catch (error: Exception) {
            // A session can change while an upload request is in flight. Do not
            // mark the previous account's durable operation failed on a 401/403.
            if (!processor.isOwnedByCurrentAccount(messageId)) return Result.success()
            val permanent = error.isPermanentMediaFailure()
            if (permanent || runAttemptCount >= MAX_ATTEMPTS - 1) {
                processor.markFailed(messageId, accountId, error.message ?: "Media upload failed.")
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    private fun Exception.isPermanentMediaFailure(): Boolean {
        val message = (message ?: "").lowercase()
        return listOf("401", "403", "42501", "22023", "p0001", "authentication required",
            "unsupported attachment", "invalid attachment", "staged media file is missing")
            .any(message::contains)
    }

    private companion object {
        const val MAX_ATTEMPTS = 12
    }
}


/**
 * Periodically cancels abandoned upload reservations. Server authorization and
 * Storage RLS remain authoritative; finalized objects cannot be deleted here.
 */
class MediaUploadCleanupWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val processor = EntryPointAccessors.fromApplication(
            applicationContext,
            MediaUploadWorkerEntryPoint::class.java
        ).uploadProcessor()
        return try {
            processor.recoverInterruptedUploads()
            processor.cleanupStaleUploads()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
