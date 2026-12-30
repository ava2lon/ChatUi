package com.ava2lon.tapchat.media.data.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

class MediaShareCleanupWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val manager = dagger.hilt.android.EntryPointAccessors.fromApplication(
            applicationContext,
            MediaShareCleanupEntryPoint::class.java
        ).shareFileManager()
        return try {
            manager.cleanupExpiredShares()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface MediaShareCleanupEntryPoint {
    fun shareFileManager(): MediaShareFileManager
}
