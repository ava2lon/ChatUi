package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface MediaTransferDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUpload(operation: MediaUploadEntity)

    @Query("SELECT * FROM media_uploads WHERE operation_id = :operationId LIMIT 1")
    suspend fun getUpload(operationId: UUID): MediaUploadEntity?

    @Query("SELECT * FROM media_uploads WHERE attachment_id = :attachmentId LIMIT 1")
    suspend fun getUploadForAttachment(attachmentId: UUID): MediaUploadEntity?

    @Query("SELECT * FROM media_uploads WHERE attachment_id = :attachmentId LIMIT 1")
    fun observeUploadForAttachment(attachmentId: UUID): Flow<MediaUploadEntity?>

    @Query("SELECT * FROM media_uploads WHERE message_id = :messageId ORDER BY created_at LIMIT 10")
    suspend fun getUploadsForMessage(messageId: UUID): List<MediaUploadEntity>

    @Query("""
        SELECT u.* FROM media_uploads u
        INNER JOIN message_attachments a ON a.id = u.attachment_id
        WHERE u.status IN ('QUEUED','UPLOADING','UPLOADED')
          AND u.updated_at <= :cutoff
          AND a.uploader_id = :uploaderId
        ORDER BY u.created_at
        LIMIT 100
    """)
    suspend fun getRecoverableUploads(cutoff: Long, uploaderId: UUID): List<MediaUploadEntity>

    @Query("""
        SELECT u.* FROM media_uploads u
        INNER JOIN message_attachments a ON a.id = u.attachment_id
        WHERE u.status != 'SENT'
          AND u.updated_at <= :cutoff
          AND a.uploader_id = :uploaderId
        ORDER BY u.updated_at
        LIMIT 100
    """)
    suspend fun getStaleUploads(cutoff: Long, uploaderId: UUID): List<MediaUploadEntity>

    @Query("UPDATE media_uploads SET storage_path = COALESCE(:storagePath, storage_path), status = :status, bytes_uploaded = :bytesUploaded, updated_at = :updatedAt, last_error = :error WHERE operation_id = :operationId")
    suspend fun updateUpload(operationId: UUID, status: String, bytesUploaded: Long, updatedAt: Long, error: String? = null, storagePath: String? = null)

    @Query("DELETE FROM media_uploads WHERE operation_id = :operationId")
    suspend fun deleteUpload(operationId: UUID)

    @Query("DELETE FROM media_uploads WHERE attachment_id = :attachmentId")
    suspend fun deleteUploadForAttachment(attachmentId: UUID)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(download: MediaDownloadEntity)

    @Query("SELECT * FROM media_downloads WHERE attachment_id = :attachmentId LIMIT 1")
    suspend fun getDownload(attachmentId: UUID): MediaDownloadEntity?

    @Query("SELECT * FROM media_downloads WHERE attachment_id = :attachmentId LIMIT 1")
    fun observeDownload(attachmentId: UUID): Flow<MediaDownloadEntity?>

    @Query("SELECT d.attachment_id, d.destination_path, a.size_bytes, d.updated_at FROM media_downloads d JOIN message_attachments a ON a.id=d.attachment_id WHERE d.status='AVAILABLE' AND d.account_id = :accountId ORDER BY d.updated_at ASC")
    suspend fun getCacheEntries(accountId: UUID): List<MediaCacheEntry>

    @Query("SELECT * FROM media_downloads WHERE account_id = :accountId")
    suspend fun getDownloadsForAccount(accountId: UUID): List<MediaDownloadEntity>

    @Query("DELETE FROM media_downloads WHERE account_id = :accountId")
    suspend fun deleteDownloadsForAccount(accountId: UUID)

    @Query("UPDATE media_downloads SET destination_path = COALESCE(:destinationPath, destination_path), status = :status, bytes_downloaded = :bytesDownloaded, updated_at = :updatedAt, last_error = :error WHERE attachment_id = :attachmentId AND account_id = :accountId")
    suspend fun updateDownload(attachmentId: UUID, accountId: UUID, status: String, bytesDownloaded: Long, updatedAt: Long, error: String? = null, destinationPath: String? = null)

    @Query("""
        SELECT d.* FROM media_downloads d
        INNER JOIN message_attachments a ON a.id = d.attachment_id
        WHERE d.status IN ('QUEUED','DOWNLOADING')
          AND d.updated_at <= :cutoff
          AND d.account_id = :accountId
        ORDER BY d.updated_at
        LIMIT 100
    """)
    suspend fun getRecoverableDownloads(cutoff: Long, accountId: UUID): List<MediaDownloadEntity>

    @Query("DELETE FROM media_downloads WHERE attachment_id = :attachmentId AND account_id = :accountId")
    suspend fun deleteDownload(attachmentId: UUID, accountId: UUID)
}

data class MediaCacheEntry(
    val attachment_id: UUID,
    val destination_path: String?,
    val size_bytes: Long,
    val updated_at: Long
)

@Dao
interface MediaAttachmentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attachment: AttachmentMetadata)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(attachments: List<AttachmentMetadata>)

    @Query("SELECT * FROM message_attachments WHERE message_id = :messageId ORDER BY created_at LIMIT 10")
    fun observeForMessage(messageId: UUID): Flow<List<AttachmentMetadata>>

    @Query("SELECT * FROM message_attachments WHERE conversation_id = :conversationId ORDER BY created_at")
    fun observeForConversation(conversationId: UUID): Flow<List<AttachmentMetadata>>

    @Query("SELECT * FROM message_attachments WHERE id = :attachmentId LIMIT 1")
    suspend fun getById(attachmentId: UUID): AttachmentMetadata?

    @Query("SELECT * FROM message_attachments WHERE message_id = :messageId ORDER BY created_at")
    suspend fun getForMessage(messageId: UUID): List<AttachmentMetadata>

    @Query("UPDATE message_attachments SET storage_path = :storagePath, thumbnail_storage_path = :thumbnailStoragePath WHERE id = :attachmentId")
    suspend fun updateStoragePaths(attachmentId: UUID, storagePath: String, thumbnailStoragePath: String?)

    @Query("UPDATE message_attachments SET transfer_state = :state, storage_path = :storagePath, error_message = :error WHERE id = :attachmentId")
    suspend fun updateTransferState(attachmentId: UUID, state: String, storagePath: String?, error: String? = null)

    @Query("""
        UPDATE message_attachments
        SET local_path = :localPath, thumbnail_local_path = :thumbnailLocalPath,
            transfer_state = 'AVAILABLE', error_message = NULL
        WHERE id = :attachmentId
          AND EXISTS (SELECT 1 FROM media_downloads d WHERE d.attachment_id = :attachmentId AND d.account_id = :accountId)
    """)
    suspend fun updateDownloadedFile(attachmentId: UUID, accountId: UUID, localPath: String, thumbnailLocalPath: String?)

    @Query("""
        UPDATE message_attachments
        SET local_path = NULL, thumbnail_local_path = NULL, transfer_state = 'SENT'
        WHERE id = :attachmentId
          AND local_path LIKE '%/media/cache/' || :accountId || '/%'
          AND EXISTS (SELECT 1 FROM media_downloads d WHERE d.attachment_id = :attachmentId AND d.account_id = :accountId)
    """)
    suspend fun clearDownloadedFile(attachmentId: UUID, accountId: UUID)

    @Query("DELETE FROM message_attachments WHERE id = :attachmentId")
    suspend fun delete(attachmentId: UUID)
}
