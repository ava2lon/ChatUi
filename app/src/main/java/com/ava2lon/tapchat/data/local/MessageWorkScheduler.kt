package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object MessageWorkScheduler {
    private const val OUTBOX_WORK = "tapchat-message-outbox"\n    private const val ATTACHMENT_OUTBOX_WORK = "tapchat-attachment-outbox"
    private const val INBOX_PERIODIC_WORK = "tapchat-inbox-sync-periodic"
    private const val INBOX_IMMEDIATE_WORK = "tapchat-inbox-sync-immediate"

    fun enqueueOutbox(context: Context) {
        val request = OneTimeWorkRequestBuilder<MessageOutboxWorker>()
            .setConstraints(networkConstraints())
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                androidx.work.WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            OUTBOX_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun enqueueAttachmentOutbox(context: Context) {\n        val request = OneTimeWorkRequestBuilder<AttachmentOutboxWorker>()\n            .setConstraints(networkConstraints())\n            .setBackoffCriteria(\n                androidx.work.BackoffPolicy.EXPONENTIAL,\n                androidx.work.WorkRequest.MIN_BACKOFF_MILLIS,\n                TimeUnit.MILLISECONDS\n            )\n            .build()\n        WorkManager.getInstance(context).enqueueUniqueWork(\n            ATTACHMENT_OUTBOX_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request\n        )\n    }\n\n    fun enqueueInboxSync(context: Context, accountId: String) {
        require(accountId.isNotBlank())
        val input = workDataOf(InboxSyncWorker.INPUT_ACCOUNT_ID to accountId)
        val periodic = PeriodicWorkRequestBuilder<InboxSyncWorker>(15, TimeUnit.MINUTES)
            .setInputData(input)
            .setConstraints(networkConstraints())
            .build()
        val immediate = OneTimeWorkRequestBuilder<InboxSyncWorker>()
            .setInputData(input)
            .setConstraints(networkConstraints())
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                androidx.work.WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            INBOX_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodic
        )
        WorkManager.getInstance(context).enqueueUniqueWork(
            INBOX_IMMEDIATE_WORK,
            ExistingWorkPolicy.REPLACE,
            immediate
        )
    }

    fun cancelInboxSync(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(INBOX_PERIODIC_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(INBOX_IMMEDIATE_WORK)
    }

    private fun networkConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
}
