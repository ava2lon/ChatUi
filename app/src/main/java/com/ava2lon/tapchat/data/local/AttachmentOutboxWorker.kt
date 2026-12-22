package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ava2lon.tapchat.data.isValidAttachmentStoragePath
import com.ava2lon.tapchat.data.remote.AttachmentRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CancellationException

class AttachmentOutboxWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val client = SupabaseClientProvider.get()
        val accountId = client.auth.currentSessionOrNull()?.user?.id ?: return Result.success()
        val dao = TapChatDatabaseProvider.get(applicationContext).chatDao()
        var activeMessageId: String? = null
        return try {
            val repository = AttachmentRepository(client)
            val pending = dao.pendingAttachments(accountId, limit = 5)
            for (local in pending) {
                if (client.auth.currentSessionOrNull()?.user?.id != accountId) return Result.success()
                val localPath = local.localAttachmentPath
                val storagePath = local.storagePath
                val file = localPath?.let(::File)
                if (file == null || !file.isFile || storagePath.isNullOrBlank() ||
                    local.fileName.isNullOrBlank() || local.mimeType.isNullOrBlank() ||
                    !isValidAttachmentStoragePath(
                        local.conversationId, accountId, local.clientMessageId,
                        local.mimeType, storagePath
                    )) {
                    dao.updateAttachmentState(accountId, local.id, "FAILED", "FAILED")
                    continue
                }

                activeMessageId = local.id
                if (dao.getMessageSyncState(accountId, local.id) == "CANCEL_REQUESTED") {
                    dao.updateAttachmentState(accountId, local.id, "ATTACHMENT_PENDING", "PAUSED")
                    activeMessageId = null
                    continue
                }
                dao.updateAttachmentProgress(accountId, local.id, 0)
                val remote = repository.uploadFileAndSend(
                    conversationId = local.conversationId,
                    clientMessageId = local.clientMessageId,
                    storagePath = storagePath,
                    fileName = local.fileName,
                    mimeType = local.mimeType,
                    file = file,
                    messageType = local.messageType,
                    caption = if (local.body == local.fileName) "" else local.body,
                    onProgress = { progress ->
                        dao.updateAttachmentProgress(accountId, local.id, progress)
                        if (dao.getMessageSyncState(accountId, local.id) == "CANCEL_REQUESTED") {
                            throw CancellationException("Attachment upload cancelled by user.")
                        }
                    },
                    shouldCancel = {
                        dao.getMessageSyncState(accountId, local.id) == "CANCEL_REQUESTED"
                    }
                )
                val createdAt = Instant.parse(remote.createdAt).toEpochMilli()
                dao.upsertMessageAndRefreshConversation(
                    local.copy(
                        id = remote.id,
                        clientMessageId = remote.clientMessageId,
                        senderId = remote.senderId,
                        body = remote.body,
                        createdAt = createdAt,
                        editedAt = remote.editedAt?.let { Instant.parse(it).toEpochMilli() },
                        deletedAt = remote.deletedAt?.let { Instant.parse(it).toEpochMilli() },
                        syncState = "SENT",
                        messageType = remote.messageType,
                        metadataJson = remote.metadata.toString(),
                        storagePath = storagePath,
                        attachmentState = "SENT",
                        uploadProgress = 100
                    )
                )
                activeMessageId = null
            }
            if (dao.pendingAttachments(accountId, limit = 1).isNotEmpty()) Result.retry()
            else Result.success()
        } catch (cancelled: CancellationException) {
            val messageId = activeMessageId
            if (messageId != null &&
                dao.getMessageSyncState(accountId, messageId) == "CANCEL_REQUESTED"
            ) {
                dao.updateAttachmentState(accountId, messageId, "ATTACHMENT_PENDING", "PAUSED")
                MessageWorkScheduler.enqueueAttachmentOutbox(applicationContext)
                Result.success()
            } else {
                throw cancelled
            }
        } catch (_: Exception) {
            activeMessageId?.let { messageId ->
                runCatching {
                    dao.updateAttachmentState(accountId, messageId, "ATTACHMENT_PENDING", "PENDING")
                }
            }
            Result.retry()
        }
    }
}
