package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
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
        return try {
            val repository = AttachmentRepository(client)
            val pending = dao.pendingAttachments(accountId, limit = 5)
            for (local in pending) {
                if (client.auth.currentSessionOrNull()?.user?.id != accountId) return Result.success()
                val localPath = local.localAttachmentPath
                val storagePath = local.storagePath
                val file = localPath?.let(::File)
                if (file == null || !file.isFile || storagePath.isNullOrBlank() ||
                    local.fileName.isNullOrBlank() || local.mimeType.isNullOrBlank()) {
                    dao.updateAttachmentState(accountId, local.id, "FAILED", "FAILED")
                    continue
                }

                val remote = repository.uploadFileAndSend(
                    conversationId = local.conversationId,
                    clientMessageId = local.clientMessageId,
                    storagePath = storagePath,
                    fileName = local.fileName,
                    mimeType = local.mimeType,
                    file = file,
                    messageType = local.messageType,
                    caption = if (local.body == local.fileName) "" else local.body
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
                        attachmentState = "SENT"
                    )
                )
            }
            if (dao.pendingAttachments(accountId, limit = 1).isNotEmpty()) Result.retry()
            else Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
