package com.ava2lon.tapchat.media.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.database.AttachmentMetadata
import com.ava2lon.tapchat.database.MediaAttachmentDao
import com.ava2lon.tapchat.database.MediaTransferDao
import com.ava2lon.tapchat.database.MediaUploadEntity
import com.ava2lon.tapchat.database.TapChatDatabase
import com.ava2lon.tapchat.media.domain.MediaValidationPolicy
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaAttachment
import com.ava2lon.tapchat.media.domain.model.MediaDownloadPreferences
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import com.ava2lon.tapchat.media.domain.repository.MediaProcessingRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.auth.auth
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class MediaRepositoryImpl @Inject constructor(
    private val database: TapChatDatabase,
    private val attachments: MediaAttachmentDao,
    private val transfers: MediaTransferDao,
    private val processing: MediaProcessingRepository,
    private val remote: MediaRemoteDataSource,
    private val clientProvider: SupabaseClientProvider,
    @ApplicationContext private val context: Context
) : MediaRepository {

    override fun observeAttachments(messageId: UUID): Flow<List<MediaAttachment>> =
        attachments.observeForMessage(messageId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getAttachmentsForMessage(messageId: UUID): List<MediaAttachment> =
        attachments.getForMessage(messageId).map { it.toDomain() }

    override fun observeConversationAttachments(conversationId: UUID): Flow<Map<UUID, List<MediaAttachment>>> =
        attachments.observeForConversation(conversationId).map { rows ->
            rows.map { it.toDomain() }.groupBy { it.messageId }
        }

    override suspend fun syncAttachments(messageIds: List<UUID>) {
        val ids = messageIds.distinct().take(100)
        if (ids.isEmpty()) return
        val remoteRows = remote.fetchAttachments(ids)
        if (remoteRows.isEmpty()) return
        database.withTransaction {
            val merged = remoteRows.map { item ->
                val existing = attachments.getById(item.id)
                AttachmentMetadata(
                    id = item.id,
                    message_id = item.messageId,
                    file_name = item.originalFilename,
                    mime_type = item.mimeType,
                    size_bytes = item.fileSizeBytes,
                    local_path = existing?.local_path?.takeIf { isLocalPathVisibleToCurrentAccount(it, item.uploaderId) },
                    created_at = item.createdAtEpochMs,
                    conversation_id = item.conversationId,
                    uploader_id = item.uploaderId,
                    attachment_type = item.type.name,
                    storage_path = item.storagePath,
                    width = item.width,
                    height = item.height,
                    duration_ms = item.durationMs,
                    thumbnail_storage_path = item.thumbnailStoragePath,
                    thumbnail_local_path = existing?.thumbnail_local_path?.takeIf { isLocalPathVisibleToCurrentAccount(it, item.uploaderId) },
                    checksum_sha256 = item.checksumSha256,
                    waveform_json = item.waveform.joinToString(prefix = "[", postfix = "]"),
                    transfer_state = existing?.transfer_state ?: MediaTransferState.SENT.name
                )
            }
            attachments.upsertAll(merged)
        }
    }

    override suspend fun stageAttachment(
        conversationId: UUID,
        messageId: UUID,
        selection: MediaSelection
    ): MediaAttachment = withContext(Dispatchers.IO) {
        val uploaderId = clientProvider.client?.auth?.currentSessionOrNull()?.user?.id?.let(UUID::fromString)
            ?: throw BackendUnavailableException()
        val inspected = processing.inspect(selection)
        var prepared = inspected
        var thumbnailPath: String? = null
        try {
            val validation = if (selection.requestedType == AttachmentType.VOICE) {
                MediaValidationPolicy.validateVoice(selection.copy(sizeBytes = inspected.sizeBytes), inspected.mimeType)
            } else {
                MediaValidationPolicy.validateSource(selection.copy(sizeBytes = inspected.sizeBytes), inspected.mimeType)
            }
            require(validation.accepted) { validation.reason ?: "Unsupported media." }
            if (validation.attachmentType == AttachmentType.IMAGE) {
                val outputExtension = if (selection.declaredMimeType == "image/png") "png" else "jpg"
                val output = File(context.filesDir, "media/staging/processed-${UUID.randomUUID()}.$outputExtension")
                prepared = try {
                    processing.processImage(selection, output.absolutePath, maxDimensionPx = 2560, quality = 88)
                } catch (firstError: Exception) {
                    runCatching { output.delete() }
                    processing.processImage(selection, output.absolutePath, maxDimensionPx = 2048, quality = 76)
                }
                require(prepared.sizeBytes <= MediaValidationPolicy.MAX_IMAGE_BYTES) {
                    "Image could not be compressed below the upload size limit."
                }
                File(inspected.localPath).delete()
            }

            val finalValidation = if (selection.requestedType == AttachmentType.VOICE) {
                MediaValidationPolicy.validateVoice(selection.copy(sizeBytes = prepared.sizeBytes), prepared.mimeType)
            } else {
                MediaValidationPolicy.validate(selection.copy(sizeBytes = prepared.sizeBytes), prepared.mimeType)
            }
            require(finalValidation.accepted) { finalValidation.reason ?: "Unsupported media." }
            if (finalValidation.attachmentType == AttachmentType.VIDEO) {
                val thumbnail = File(context.filesDir, "media/staging/thumbnail-" + UUID.randomUUID() + ".jpg")
                thumbnailPath = processing.createVideoThumbnail(prepared.localPath, thumbnail.absolutePath)
                    ?.takeIf { path ->
                        val file = File(path)
                        file.isFile && file.length() in 1..MAX_THUMBNAIL_BYTES
                    }
                if (thumbnailPath == null) thumbnail.delete()
            }
            val attachmentId = UUID.randomUUID()
            val operationId = UUID.randomUUID()
            val now = System.currentTimeMillis()
            val row = AttachmentMetadata(
                id = attachmentId,
                message_id = messageId,
                file_name = safeFilename(selection.displayName),
                mime_type = prepared.mimeType,
                size_bytes = prepared.sizeBytes,
                local_path = prepared.localPath,
                created_at = now,
                conversation_id = conversationId,
                uploader_id = uploaderId,
                attachment_type = finalValidation.attachmentType?.name ?: error("Attachment type missing."),
                checksum_sha256 = prepared.checksumSha256,
                width = prepared.width,
                height = prepared.height,
                duration_ms = prepared.durationMs,
                thumbnail_local_path = thumbnailPath,
                waveform_json = selection.waveform.map { it.coerceIn(0f, 1f) }.take(80).joinToString(prefix = "[", postfix = "]"),
                transfer_state = MediaTransferState.QUEUED.name
            )
            val upload = MediaUploadEntity(
                operation_id = operationId,
                attachment_id = attachmentId,
                conversation_id = conversationId,
                message_id = messageId,
                source_uri = selection.sourceUri,
                staged_path = prepared.localPath,
                storage_path = null,
                status = MediaTransferState.QUEUED.name,
                bytes_total = prepared.sizeBytes,
                created_at = now,
                updated_at = now
            )
            database.withTransaction {
                attachments.insert(row)
                transfers.upsertUpload(upload)
            }
            row.toDomain()
        } catch (error: Throwable) {
            if (prepared.localPath != inspected.localPath) File(prepared.localPath).delete()
            thumbnailPath?.let(::File)?.delete()
            File(inspected.localPath).delete()
            throw error
        }
    }

    override suspend fun markAttachmentSent(attachmentId: UUID, storagePath: String) {
        val upload = transfers.getUploadForAttachment(attachmentId)
        database.withTransaction {
            attachments.updateTransferState(attachmentId, MediaTransferState.SENT.name, storagePath)
            if (upload != null) {
                transfers.updateUpload(
                    operationId = upload.operation_id,
                    status = MediaTransferState.SENT.name,
                    bytesUploaded = upload.bytes_total,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    override suspend fun markAttachmentAvailable(attachmentId: UUID, accountId: UUID, localPath: String, thumbnailLocalPath: String?) {
        attachments.updateDownloadedFile(attachmentId, accountId, localPath, thumbnailLocalPath)
    }

    override suspend fun markAttachmentFailed(attachmentId: UUID, reason: String?) {
        val upload = transfers.getUploadForAttachment(attachmentId)
        database.withTransaction {
            attachments.updateTransferState(attachmentId, MediaTransferState.FAILED.name, null, reason?.take(300))
            if (upload != null) {
                transfers.updateUpload(
                    operationId = upload.operation_id,
                    status = MediaTransferState.FAILED.name,
                    bytesUploaded = upload.bytes_uploaded,
                    updatedAt = System.currentTimeMillis(),
                    error = reason?.take(300)
                )
            }
        }
    }

    override suspend fun removeUnsentAttachment(attachmentId: UUID) {
        val row = attachments.getById(attachmentId) ?: return
        check(row.transfer_state != MediaTransferState.SENT.name) {
            "Sent attachments must be removed through the message deletion policy."
        }
        database.withTransaction {
            transfers.deleteUploadForAttachment(attachmentId)
            attachments.delete(attachmentId)
        }
        row.local_path?.let(::File)?.delete()
        row.thumbnail_local_path?.let(::File)?.delete()
    }

    private fun AttachmentMetadata.toDomain() = MediaAttachment(
        id = id,
        messageId = message_id,
        conversationId = conversation_id,
        uploaderId = uploader_id,
        type = AttachmentType.valueOf(attachment_type),
        storagePath = storage_path,
        originalFilename = file_name,
        mimeType = mime_type,
        fileSizeBytes = size_bytes,
        width = width,
        height = height,
        durationMs = duration_ms,
        thumbnailStoragePath = thumbnail_storage_path,
        thumbnailLocalPath = thumbnail_local_path?.takeIf { isLocalPathVisibleToCurrentAccount(it, uploader_id) },
        checksumSha256 = checksum_sha256,
        waveform = waveform_json.removePrefix("[").removeSuffix("]").split(",").mapNotNull { it.trim().toFloatOrNull() }.filter { it in 0f..1f }.take(80),
        localPath = local_path?.takeIf { isLocalPathVisibleToCurrentAccount(it, uploader_id) },
        transferState = runCatching { MediaTransferState.valueOf(transfer_state) }.getOrDefault(MediaTransferState.FAILED),
        createdAtEpochMs = created_at
    )

 
    private fun isLocalPathVisibleToCurrentAccount(rawPath: String, uploaderId: UUID): Boolean {
        val file = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return false
        val stagingRoot = runCatching { File(context.filesDir, "media/staging").canonicalFile }.getOrNull()
        val activeAccountId = currentAccountId()
        val cacheRoot = activeAccountId?.let {
            runCatching { File(File(context.filesDir, "media/cache"), it.toString()).canonicalFile }.getOrNull()
        }
        fun isInside(root: File?): Boolean = root != null &&
            file.canonicalPath.startsWith(root.canonicalPath + File.separator)
        // Staged outgoing files are visible only to their uploader. Downloaded files
        // are visible only from that uploader's account-specific cache partition.
        return file.isFile && (isInside(stagingRoot) && uploaderId == activeAccountId || isInside(cacheRoot))
    }

    private fun currentAccountId(): UUID? = clientProvider.client?.auth?.currentSessionOrNull()
        ?.user?.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    private companion object { const val MAX_THUMBNAIL_BYTES = 2L * 1024L * 1024L }

    private fun safeFilename(value: String): String =
        value.substringAfterLast('/').substringAfterLast('\\').filterNot { it.code < 0x20 }.take(255).ifBlank { "attachment" }
}
