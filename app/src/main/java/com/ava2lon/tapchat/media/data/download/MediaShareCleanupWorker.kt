package com.ava2lon.tapchat.media.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class MediaShareCleanupWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val manager = androidx.hilt.android.EntryPointAccessors.fromApplication(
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
