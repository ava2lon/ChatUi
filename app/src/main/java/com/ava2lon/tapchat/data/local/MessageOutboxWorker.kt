package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CancellationException

class MessageOutboxWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val client = SupabaseClientProvider.get()
        val accountId = client.auth.currentSessionOrNull()?.user?.id ?: return Result.success()
        return try {
            val dao = TapChatDatabaseProvider.get(applicationContext).chatDao()
            MessageSyncRepository(client, dao).syncPending(accountId)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Never mark a queued message as permanently failed due to a transient outage.
            Result.retry()
        }
    }
}