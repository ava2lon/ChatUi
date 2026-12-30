package com.ava2lon.tapchat.media.data.download

import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaTransferDao
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class MediaCacheManager @Inject constructor(
    private val transfers: MediaTransferDao,
    private val attachments: MediaAttachmentDao
) {
    suspend fun evictIfNeeded(protectedAttachmentId: UUID) = withContext(Dispatchers.IO) {
        val entries = transfers.getCacheEntries()
        var cachedBytes = entries.sumOf { it.size_bytes }
        if (cachedBytes <= MAX_CACHE_BYTES) return@withContext
        for (entry in entries) {
            if (cachedBytes <= MAX_CACHE_BYTES) break
            if (entry.attachment_id == protectedAttachmentId) continue
            val path = entry.destination_path ?: continue
            if (File(path).delete()) {
                transfers.deleteDownload(entry.attachment_id)
                attachments.clearDownloadedFile(entry.attachment_id)
                cachedBytes -= entry.size_bytes
            }
        }
    }

    private companion object {
        const val MAX_CACHE_BYTES = 500L * 1024L * 1024L
    }
}
