package com.ava2lon.tapchat.media.data.download

import android.content.Context
import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaTransferDao
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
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
    private val attachments: MediaAttachmentDao,
    private val remote: MediaRemoteDataSource
) {
    private val lock = Any()
    private val leaseCounts = mutableMapOf<UUID, Int>()
    private val pendingDeletes = mutableMapOf<UUID, List<File>>()

    /** Keeps a downloaded file out of eviction while a long-lived consumer has it loaded. */
    fun acquire(attachmentId: UUID) {
        synchronized(lock) { leaseCounts[attachmentId] = (leaseCounts[attachmentId] ?: 0) + 1 }
    }

    fun release(attachmentId: UUID) {
        synchronized(lock) {
            val remaining = (leaseCounts[attachmentId] ?: 0) - 1
            if (remaining <= 0) {
                leaseCounts.remove(attachmentId)
                pendingDeletes.remove(attachmentId).orEmpty().forEach { it.delete() }
            } else {
                leaseCounts[attachmentId] = remaining
            }
        }
    }

    /**
     * Removes app-private staged/cache files after a message is deleted.
     * Active playback/view leases defer physical deletion until the last release.
     * Isolated document share copies are intentionally left to their 30-day cleanup.
     */
    suspend fun removeAttachmentFiles(attachment: com.ava2lon.tapchat.media.domain.model.MediaAttachment) =
        withContext(Dispatchers.IO) {
            val accountId = remote.currentUserId() ?: return@withContext
            val roots = buildList {
                add(File(File(context.filesDir, "media/cache"), accountId.toString()).canonicalFile)
                if (attachment.uploaderId == accountId) {
                    add(File(context.filesDir, "media/staging").canonicalFile)
                }
            }
            val candidates = (listOfNotNull(attachment.localPath, attachment.thumbnailLocalPath) +
                // A download worker may have created a partial file before the
                // attachment's final localPath was committed to Room.
                roots.first().listFiles().orEmpty()
                    .filter { it.name.startsWith("${attachment.id}.") && it.name.endsWith(".part") }
                    .map { it.absolutePath })
                .distinct()
                .mapNotNull { raw ->
                    runCatching { File(raw).canonicalFile }.getOrNull()?.takeIf { file ->
                        roots.any { root ->
                            file.canonicalPath.startsWith(root.canonicalPath + File.separator)
                        } && file.isFile
                    }
                }
            synchronized(lock) {
                if (leaseCounts.containsKey(attachment.id)) {
                    pendingDeletes[attachment.id] = (pendingDeletes[attachment.id].orEmpty() + candidates).distinct()
                } else {
                    candidates.forEach { it.delete() }
                }
            }
        }

    /** Removes files from the pre-account-scoped shared cache root on app startup. */
    suspend fun clearLegacySharedCache() = withContext(Dispatchers.IO) {
        val root = File(context.filesDir, "media/cache").canonicalFile
        root.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
            val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
            if (canonical.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
                canonical.delete()
            }
        }
    }

    /** Purges one account's private cache on logout or account replacement. */
    suspend fun clearAccountCache(accountId: UUID) = withContext(Dispatchers.IO) {
        val entries = transfers.getCacheEntries(accountId)
        entries.forEach { entry ->
            attachments.clearDownloadedFile(entry.attachment_id, accountId)
            transfers.deleteDownload(entry.attachment_id, accountId)
        }
        val cacheBase = File(context.filesDir, "media/cache").canonicalFile
        val root = File(cacheBase, accountId.toString()).canonicalFile
        if (!root.canonicalPath.startsWith(cacheBase.canonicalPath + File.separator)) return@withContext
        val files = root.listFiles().orEmpty().filter { it.isFile }
        files.forEach { file ->
            val attachmentId = runCatching {
                UUID.fromString(file.name.substringBefore('.'))
            }.getOrNull()
            synchronized(lock) {
                if (attachmentId != null && leaseCounts.containsKey(attachmentId)) {
                    pendingDeletes[attachmentId] = (pendingDeletes[attachmentId].orEmpty() + file).distinct()
                } else {
                    file.delete()
                }
            }
        }
        root.delete()
    }

    suspend fun evictIfNeeded(protectedAttachmentId: UUID) = withContext(Dispatchers.IO) {
        val accountId = remote.currentUserId() ?: return@withContext
        val cacheRoot = File(File(context.filesDir, "media/cache"), accountId.toString()).canonicalFile
        val cachePrefix = cacheRoot.canonicalPath + File.separator
        val entries = transfers.getCacheEntries(accountId).filter { entry ->
            val path = entry.destination_path ?: return@filter false
            val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return@filter false
            file.canonicalPath.startsWith(cachePrefix)
        }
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
                transfers.deleteDownload(entry.attachment_id, accountId)
                attachments.clearDownloadedFile(entry.attachment_id, accountId)
                cachedBytes = (cachedBytes - entry.size_bytes - (thumbnailSizes[entry.attachment_id] ?: 0L)).coerceAtLeast(0L)
            }
        }
    }

    private companion object {
        const val MAX_CACHE_BYTES = 500L * 1024L * 1024L
    }
}
