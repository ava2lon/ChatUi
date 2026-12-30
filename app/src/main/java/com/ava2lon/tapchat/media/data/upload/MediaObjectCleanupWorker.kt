package com.ava2lon.tapchat.media.data.upload

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

@Singleton
class MediaObjectCleanupProcessor @Inject constructor(
    private val remote: MediaRemoteDataSource
) {
    suspend fun processBatch(): Boolean {
        var needsRetry = false
        repeat(MAX_BATCHES_PER_RUN) { batchIndex ->
            val jobs = remote.claimMediaObjectCleanup(BATCH_SIZE)
            if (jobs.isEmpty()) return needsRetry
            for (job in jobs) {
                try {
                    val completed = remote.deleteQueuedMediaObject(job)
                    if (!completed) {
                        // A false acknowledgement means either the lease expired or
                        // Storage still reports the object. Never discard the queue row.
                        runCatching {
                            remote.retryMediaObjectCleanup(job, "Storage object still exists or cleanup lease expired.")
                        }
                        needsRetry = true
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // If this retry RPC also fails, the ten-minute server lease expires
                    // and makes the same durable job claimable again.
                    runCatching {
                        remote.retryMediaObjectCleanup(job, error.message ?: "Storage cleanup failed.")
                    }
                    needsRetry = true
                }
            }
            // More than one batch is drained per run, but keep worker execution bounded.
            if (batchIndex == MAX_BATCHES_PER_RUN - 1 && jobs.size == BATCH_SIZE) {
                needsRetry = true
            }
        }
        return needsRetry
    }

    private companion object {
        const val BATCH_SIZE = 20
        const val MAX_BATCHES_PER_RUN = 5
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaObjectCleanupWorkerEntryPoint {
    fun cleanupProcessor(): MediaObjectCleanupProcessor
}

class MediaObjectCleanupWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val processor = EntryPointAccessors.fromApplication(
            applicationContext,
            MediaObjectCleanupWorkerEntryPoint::class.java
        ).cleanupProcessor()
        return try {
            if (processor.processBatch()) Result.retry() else Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

/** Schedules authenticated, uploader-scoped remote cleanup while the app is installed. */
@Singleton
class MediaObjectCleanupScheduler @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext context: Context
) {
    init {
        val request = PeriodicWorkRequestBuilder<MediaObjectCleanupWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private companion object {
        const val WORK_NAME = "tapchat-media-object-cleanup"
    }
}
