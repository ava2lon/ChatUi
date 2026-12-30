package com.ava2lon.tapchat.media.data.download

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
import com.ava2lon.tapchat.database.MediaDownloadEntity
import com.ava2lon.tapchat.database.MediaTransferDao
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.AutomaticDownloadPolicy
import com.ava2lon.tapchat.media.domain.model.MediaDownloadPreferences
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.domain.repository.MediaDownloadRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

@Singleton
class MediaDownloadRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val attachments: MediaAttachmentDao,
    private val transfers: MediaTransferDao,
    private val remote: MediaRemoteDataSource
) : MediaDownloadRepository {
    private val workManager = WorkManager.getInstance(context)

    init {
        val recovery = PeriodicWorkRequestBuilder<MediaDownloadRecoveryWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        workManager.enqueueUniquePeriodicWork(
            RECOVERY_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            recovery
        )
    }
    private val preferencesStore = context.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE)
    private val preferences = MutableStateFlow(readPreferences())

    override fun download(attachmentId: UUID): Flow<MediaTransferProgress> = channelFlow {
        enqueue(attachmentId, manual = true)
        val observer = launch {
            transfers.observeDownload(attachmentId).collect { row ->
                if (row != null) {
                    val state = runCatching { MediaTransferState.valueOf(row.status) }
                        .getOrDefault(MediaTransferState.FAILED)
                    send(MediaTransferProgress(attachmentId, row.bytes_downloaded, row.bytes_total, state))
                    if (state in TERMINAL_STATES) close()
                }
            }
        }
        awaitClose { observer.cancel() }
    }

    override suspend fun enqueue(attachmentId: UUID, manual: Boolean) {
        val accountId = remote.currentUserId()
            ?: throw CancellationException("Media download paused until an account is signed in.")
        val attachment = attachments.getById(attachmentId) ?: return
        val current = preferences.value
        if (!manual && !shouldAutoDownload(AttachmentType.valueOf(attachment.attachment_type), attachment.size_bytes, current)) return
        val existing = transfers.getDownload(attachmentId)
        val existingForAccount = existing?.takeIf { it.account_id == accountId }
        val accountCacheRoot = File(File(context.filesDir, "media/cache"), accountId.toString()).canonicalFile
        val accountCachePrefix = accountCacheRoot.canonicalPath + File.separator
        val existingFileIsAccountScoped = existingForAccount?.destination_path?.let { raw ->
            runCatching { File(raw).canonicalFile }.getOrNull()?.let { file ->
                file.isFile && file.canonicalPath.startsWith(accountCachePrefix)
            }
        } == true
        if (existing?.status == MediaTransferState.AVAILABLE.name && existingFileIsAccountScoped) return
        if (existingForAccount != null &&
            (existingForAccount.status == MediaTransferState.QUEUED.name || existingForAccount.status == MediaTransferState.DOWNLOADING.name)
        ) return
        val networkType = if (!manual && current.policy == AutomaticDownloadPolicy.WIFI_ONLY) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        val destinationDirectory = accountCacheRoot.apply { mkdirs() }
        val extension = attachment.file_name.substringAfterLast('.', "bin")
            .lowercase().filter { it.isLetterOrDigit() }.take(8).ifBlank { "bin" }
        val destination = File(destinationDirectory, "$attachmentId.$extension")
        transfers.upsertDownload(
            MediaDownloadEntity(
                attachment_id = attachmentId,
                account_id = accountId,
                destination_path = if (existingFileIsAccountScoped) existing?.destination_path else destination.absolutePath,
                status = MediaTransferState.QUEUED.name,
                bytes_total = attachment.size_bytes,
                bytes_downloaded = existingForAccount?.bytes_downloaded ?: 0L,
                attempt_count = existingForAccount?.attempt_count ?: 0,
                updated_at = System.currentTimeMillis()
            )
        )
        val constraints = Constraints.Builder().setRequiredNetworkType(networkType).build()
        val request = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
            .setInputData(
                Data.Builder()
                    .putString(KEY_ATTACHMENT_ID, attachmentId.toString())
                    .putString(KEY_ACCOUNT_ID, accountId.toString())
                    .build()
            )
            .setConstraints(constraints)
            .addTag(accountId.toString())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(workName(attachmentId, accountId), ExistingWorkPolicy.KEEP, request)
    }

    override suspend fun cancel(attachmentId: UUID) {
        val accountId = remote.currentUserId() ?: return
        val row = transfers.getDownload(attachmentId) ?: return
        if (row.account_id != accountId) return
        workManager.cancelUniqueWork(workName(attachmentId, accountId))
        row.destination_path?.let { File(it + ".part").delete() }
        transfers.updateDownload(
            attachmentId,
            accountId,
            MediaTransferState.CANCELLED.name,
            row.bytes_downloaded,
            System.currentTimeMillis(),
            "Cancelled by user.",
            row.destination_path
        )
    }

    override suspend fun updatePreferences(preferences: MediaDownloadPreferences) {
        this.preferences.value = preferences
        preferencesStore.edit()
            .putString(KEY_POLICY, preferences.policy.name)
            .putBoolean(KEY_IMAGES, preferences.autoDownloadImages)
            .putBoolean(KEY_VIDEOS, preferences.autoDownloadVideos)
            .putBoolean(KEY_AUDIO, preferences.autoDownloadAudio)
            .putBoolean(KEY_DOCUMENTS, preferences.autoDownloadDocuments)
            .putLong(KEY_LARGE_THRESHOLD, preferences.largeFileThresholdBytes)
            .apply()
    }

    override fun observePreferences(): Flow<MediaDownloadPreferences> = preferences

    private fun shouldAutoDownload(
        type: AttachmentType,
        sizeBytes: Long,
        value: MediaDownloadPreferences
    ): Boolean {
        if (value.policy == AutomaticDownloadPolicy.NEVER || sizeBytes > value.largeFileThresholdBytes) return false
        return when (type) {
            AttachmentType.IMAGE -> value.autoDownloadImages
            AttachmentType.VIDEO -> value.autoDownloadVideos
            AttachmentType.AUDIO, AttachmentType.VOICE -> value.autoDownloadAudio
            AttachmentType.DOCUMENT -> value.autoDownloadDocuments
        }
    }

    private fun readPreferences(): MediaDownloadPreferences {
        val policy = runCatching {
            AutomaticDownloadPolicy.valueOf(preferencesStore.getString(KEY_POLICY, null) ?: "")
        }.getOrDefault(AutomaticDownloadPolicy.WIFI_ONLY)
        return MediaDownloadPreferences(
            policy = policy,
            autoDownloadImages = preferencesStore.getBoolean(KEY_IMAGES, true),
            autoDownloadVideos = preferencesStore.getBoolean(KEY_VIDEOS, false),
            autoDownloadAudio = preferencesStore.getBoolean(KEY_AUDIO, true),
            autoDownloadDocuments = preferencesStore.getBoolean(KEY_DOCUMENTS, false),
            largeFileThresholdBytes = preferencesStore.getLong(KEY_LARGE_THRESHOLD, 10L * 1024L * 1024L)
                .coerceIn(1L * 1024L * 1024L, 50L * 1024L * 1024L)
        )
    }

    private fun workName(id: UUID, accountId: UUID) = "$UNIQUE_WORK_PREFIX$accountId-$id"

    companion object {
        const val KEY_ATTACHMENT_ID = "attachment_id"
        const val KEY_ACCOUNT_ID = "account_id"
        private const val PREFERENCES_FILE = "tapchat_media_download_preferences"
        private const val UNIQUE_WORK_PREFIX = "tapchat-media-download-"
        private const val RECOVERY_WORK_NAME = "tapchat-media-download-recovery"
        private const val KEY_POLICY = "policy"
        private const val KEY_IMAGES = "images"
        private const val KEY_VIDEOS = "videos"
        private const val KEY_AUDIO = "audio"
        private const val KEY_DOCUMENTS = "documents"
        private const val KEY_LARGE_THRESHOLD = "large_threshold"
        private val TERMINAL_STATES = setOf(
            MediaTransferState.AVAILABLE,
            MediaTransferState.FAILED,
            MediaTransferState.CANCELLED
        )
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaDownloadWorkerEntryPoint {
    fun downloadProcessor(): MediaDownloadProcessor
}

class MediaDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(MediaDownloadRepositoryImpl.KEY_ATTACHMENT_ID)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: return Result.failure()
        val accountId = inputData.getString(MediaDownloadRepositoryImpl.KEY_ACCOUNT_ID)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: return Result.success() // Ignore work enqueued by a pre-account-scoped app version.
        val processor = EntryPointAccessors.fromApplication(
            applicationContext,
            MediaDownloadWorkerEntryPoint::class.java
        ).downloadProcessor()
        return try {
            processor.process(id, accountId)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val message = (error.message ?: "").lowercase()
            val permanent = listOf("401", "403", "404", "413", "42501", "invalid attachment", "checksum verification")
                .any(message::contains)
            if (permanent || runAttemptCount >= MAX_ATTEMPTS - 1) {
                processor.markFailed(id, accountId, error.message ?: "Media download failed.")
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 10
    }
}


class MediaDownloadRecoveryWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val processor = EntryPointAccessors.fromApplication(
            applicationContext,
            MediaDownloadWorkerEntryPoint::class.java
        ).downloadProcessor()
        return try {
            processor.recoverInterruptedDownloads()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
