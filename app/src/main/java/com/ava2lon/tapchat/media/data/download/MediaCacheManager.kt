package com.ava2lon.tapchat.media.data.download

import android.content.Context
import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaTransferDao
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class MediaCacheManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transfers: MediaTransferDao,
    private val attachments: MediaAttachmentDao
) {
    private val lock = Any()
    private val leaseCounts = mutableMapOf<UUID, Int>()

    /** Keeps a downloaded file out of eviction while a long-lived consumer has it loaded. */
    fun acquire(attachmentId: UUID) {
        synchronized(lock) { leaseCounts[attachmentId] = (leaseCounts[attachmentId] ?: 0) + 1 }
    }

    fun release(attachmentId: UUID) {
        synchronized(lock) {
            val remaining = (leaseCounts[attachmentId] ?: 0) - 1
            if (remaining <= 0) leaseCounts.remove(attachmentId) else leaseCounts[attachmentId] = remaining
        }
    }

    suspend fun evictIfNeeded(protectedAttachmentId: UUID) = withContext(Dispatchers.IO) {
        val entries = transfers.getCacheEntries()
        val cacheRoot = File(context.filesDir, "media/cache").canonicalFile
        val cachePrefix = cacheRoot.canonicalPath + File.separator
        suspend fun thumbnailBytes(attachmentId: UUID): Long {
            val path = attachments.getById(attachmentId)?.thumbnail_local_path ?: return 0L
            val thumbnail = runCatching { File(path).canonicalFile }.getOrNull() ?: return 0L
            return if (thumbnail.canonicalPath.startsWith(cachePrefix) && thumbnail.isFile) thumbnail.length() else 0L
        }
        val thumbnailSizes = mutableMapOf<UUID, Long>()
        for (entry in entries) thumbnailSizes[entry.attachment_id] = thumbnailBytes(entry.attachment_id)
        var cachedBytes = entries.sumOf { it.size_bytes.coerceAtLeast(0L) + (thumbnailSizes[it.attachment_id] ?: 0L) }
        if (cachedBytes <= MAX_CACHE_BYTES) return@withContext

        for (entry in entries) {
            if (cachedBytes <= MAX_CACHE_BYTES) break
            if (entry.attachment_id == protectedAttachmentId) continue
            val path = entry.destination_path ?: continue
            val file = runCatching { File(path).canonicalFile }.getOrNull() ?: continue
            if (!file.canonicalPath.startsWith(cachePrefix) || !file.isFile) continue

            // Lease acquisition uses the same monitor, preventing a player from
            // acquiring the file between the final lease check and deletion.
            val deleted = synchronized(lock) {
                if (leaseCounts.containsKey(entry.attachment_id)) false else file.delete()
            }
            if (deleted) {
                val thumbnailPath = attachments.getById(entry.attachment_id)?.thumbnail_local_path
                thumbnailPath?.let { rawPath ->
                    runCatching { File(rawPath).canonicalFile }.getOrNull()?.let { thumbnail ->
                        if (thumbnail.canonicalPath.startsWith(cachePrefix) && thumbnail.isFile) {
                            thumbnail.delete()
                        }
                    }
                }
                transfers.deleteDownload(entry.attachment_id)
                attachments.clearDownloadedFile(entry.attachment_id)
                cachedBytes = (cachedBytes - entry.size_bytes - (thumbnailSizes[entry.attachment_id] ?: 0L)).coerceAtLeast(0L)
            }
        }
    }

    private companion object {
        const val MAX_CACHE_BYTES = 500L * 1024L * 1024L
    }
}
