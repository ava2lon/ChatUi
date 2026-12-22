package com.ava2lon.tapchat.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ava2lon.tapchat.MainActivity
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.ava2lon.tapchat.R
import com.ava2lon.tapchat.data.remote.PushTokenRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class TapChatFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val client = com.ava2lon.tapchat.data.remote.SupabaseClientProvider.get()
        val repository = PushTokenRepository(client, applicationContext)
        repository.cacheToken(token)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val accountId = client.auth.currentSessionOrNull()?.user?.id ?: return@launch
            runCatching { repository.register(accountId, token) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        ensureMessageChannel(this)

        val conversationId = message.data["conversation_id"].orEmpty()
        val title = message.data["title"]
            ?: message.notification?.title
            ?: "New TapChat message"
        // Do not display message text by default. The sender may include a
        // privacy-safe preview only after the user opts into previews.
        val body = message.data["body"]
            ?: message.notification?.body
            ?: "Open TapChat to view your message."

        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (conversationId.isNotBlank()) putExtra(EXTRA_CONVERSATION_ID, conversationId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            conversationId.hashCode(),
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.sym_action_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        try {
            NotificationManagerCompat.from(this).notify(
                conversationId.hashCode().takeIf { it != 0 } ?: System.currentTimeMillis().toInt(),
                notification
            )
        } catch (_: SecurityException) {
            // Android 13+ permission has not been granted; do not crash message delivery.
        }
    }

    companion object {
        const val CHANNEL_ID = "tapchat_messages"
        const val EXTRA_CONVERSATION_ID = "tapchat.conversation_id"

        fun ensureMessageChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Messages",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifications for new TapChat messages"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }
}
