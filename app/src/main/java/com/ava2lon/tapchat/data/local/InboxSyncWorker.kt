package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CancellationException

/**
 * Periodic catch-up for conversations while the UI is not running.
 * WorkManager enforces connectivity and accountId prevents stale work from
 * syncing data after the user switches accounts.
 */
class InboxSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val expectedAccountId = inputData.getString(INPUT_ACCOUNT_ID)
            ?: return Result.failure()
        val client = SupabaseClientProvider.get()
        val currentAccountId = client.auth.currentSessionOrNull()?.user?.id
            ?: return Result.success()
        if (currentAccountId != expectedAccountId) return Result.success()

        return try {
            val dao = TapChatDatabaseProvider.get(applicationContext).chatDao()
            val directoryRepository = DirectoryRepository(client, dao)
            directoryRepository.refreshConversations(expectedAccountId)
            val conversations = dao.getConversations(expectedAccountId, limit = 50)
            val syncRepository = MessageSyncRepository(client, dao)
            for (conversation in conversations) {
                syncRepository.syncMessagesAfter(expectedAccountId, conversation.id, maxPages = 3)
            }
            // Recompute unread counts after newly recovered messages have reached Room.
            directoryRepository.refreshConversations(expectedAccountId)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val INPUT_ACCOUNT_ID = "tapchat.account_id"
    }
}
