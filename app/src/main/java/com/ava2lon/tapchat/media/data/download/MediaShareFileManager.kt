package com.ava2lon.tapchat.media.data.download

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class MediaShareFileManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    init {
        val request = PeriodicWorkRequestBuilder<MediaShareCleanupWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            CLEANUP_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    suspend fun createShareCopy(sourcePath: String, displayName: String): File = withContext(Dispatchers.IO) {
        val source = File(sourcePath).canonicalFile
        val cacheRoot = File(context.filesDir, "media/cache").canonicalFile
        require(source.path.startsWith(cacheRoot.path + File.separator) && source.isFile) {
            "Downloaded attachment is unavailable."
        }
        require(source.length() in 1..MAX_SHARE_BYTES) { "Attachment exceeds the supported share size." }

        val directory = File(context.filesDir, "media/share").apply {
            if (!exists() && !mkdirs()) throw IOException("Unable to prepare attachment sharing.")
        }.canonicalFile
        val extension = displayName.substringAfterLast('.', "bin")
            .lowercase().filter { it.isLetterOrDigit() }.take(8).ifBlank { "bin" }
        val destination = File(directory, "${UUID.randomUUID()}.$extension")
        try {
            source.inputStream().use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            check(destination.length() == source.length()) { "Attachment copy was incomplete." }
            destination
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    suspend fun cleanupExpiredShares() = withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "media/share").canonicalFile
        if (!directory.exists()) return@withContext
        val cutoff = System.currentTimeMillis() - SHARE_RETENTION_MS
        directory.listFiles()?.forEach { file ->
            val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
            if (canonical.parentFile == directory && canonical.isFile && canonical.lastModified() < cutoff) {
                canonical.delete()
            }
        }
    }

    private companion object {
        const val MAX_SHARE_BYTES = 50L * 1024L * 1024L
        const val SHARE_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
        const val CLEANUP_WORK_NAME = "tapchat-media-share-cleanup"
    }
}
