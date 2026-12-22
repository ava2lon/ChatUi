package com.ava2lon.tapchat.data.local

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

object MessageWorkScheduler {
    private const val OUTBOX_WORK = "tapchat-message-outbox"

    fun enqueueOutbox(context: Context) {
        val request = OneTimeWorkRequestBuilder<MessageOutboxWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                androidx.work.WorkRequest.MIN_BACKOFF_MILLIS,
                java.util.concurrent.TimeUnit.MILLISECONDS
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            OUTBOX_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}