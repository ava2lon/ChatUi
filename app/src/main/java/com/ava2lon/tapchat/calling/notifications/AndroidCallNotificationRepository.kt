package com.ava2lon.tapchat.calling.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.ava2lon.tapchat.MainActivity
import com.ava2lon.tapchat.R
import com.ava2lon.tapchat.calling.domain.model.CallInvite
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.repository.CallNotificationRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidCallNotificationRepository @Inject constructor(
    @ApplicationContext private val context: Context
) : CallNotificationRepository {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun showIncomingCall(invite: CallInvite) {
        createChannel()
        val person = Person.Builder()
            .setName(invite.callerName ?: "TapChat contact")
            .setKey(invite.callerId.toString())
            .build()
        val answer = actionIntent(invite.callId, CallActionReceiver.ACTION_ACCEPT)
        val decline = actionIntent(invite.callId, CallActionReceiver.ACTION_REJECT)
        val open = PendingIntent.getActivity(
            context,
            invite.callId.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_CALL_ID, invite.callId.toString())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val style = NotificationCompat.CallStyle.forIncomingCall(person, decline, answer)
            .setIsVideo(invite.type == CallType.VIDEO)
        val timeout = (invite.expiresAt.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(1_000L)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (invite.type == CallType.VIDEO) "Incoming video call" else "Incoming voice call")
            .setContentText(invite.callerName ?: "TapChat contact")
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setStyle(style)
            .setOngoing(true)
            .setTimeoutAfter(timeout)
            .setAutoCancel(false)
            .build()
        manager.notify(invite.callId.hashCode(), notification)
    }

    override suspend fun showMissedCall(callId: UUID) {
        createChannel()
        val open = PendingIntent.getActivity(
            context,
            callId.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_CALL_ID, callId.toString())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            callId.hashCode(),
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Missed call")
                .setContentText("Tap to view call history")
                .setContentIntent(open)
                .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
                .setAutoCancel(true)
                .build()
        )
    }

    override suspend fun cancelCallNotification(callId: UUID) {
        manager.cancel(callId.hashCode())
    }

    private fun actionIntent(callId: UUID, action: String) = PendingIntent.getBroadcast(
        context,
        callId.hashCode() + action.hashCode(),
        Intent(context, CallActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_CALL_ID, callId.toString())
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Incoming and missed TapChat calls"
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }

    companion object {
        const val EXTRA_CALL_ID = "call_id"
        private const val CHANNEL_ID = "tapchat_calls"
    }
}
