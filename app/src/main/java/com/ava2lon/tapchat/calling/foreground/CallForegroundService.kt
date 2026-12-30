package com.ava2lon.tapchat.calling.foreground

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import com.ava2lon.tapchat.MainActivity
import java.util.UUID

/**
 * Keeps an already user-started call visible to the system while microphone/camera capture is active.
 * This service never starts capture itself; the call coordinator must obtain runtime permissions first.
 */
class CallForegroundService : Service() {
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID)
                    ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: run {
                        stopSelf(startId)
                        return START_NOT_STICKY
                    }
                val isVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
                val cameraActive = intent.getBooleanExtra(EXTRA_CAMERA_ACTIVE, isVideo)
                val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    if (cameraActive) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
                ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(callId, isVideo), type)
                return START_NOT_STICKY
            }
            else -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(callId: UUID, isVideo: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId.toString())
        }
        val contentIntent = PendingIntent.getActivity(
            this, callId.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, com.ava2lon.tapchat.calling.notifications.CallActionReceiver::class.java).apply {
            action = com.ava2lon.tapchat.calling.notifications.CallActionReceiver.ACTION_END
            putExtra(com.ava2lon.tapchat.calling.notifications.AndroidCallNotificationRepository.EXTRA_CALL_ID, callId.toString())
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            this, NOTIFICATION_ID + 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val person = Person.Builder().setName("TapChat contact").build()
        val style = NotificationCompat.CallStyle.forOngoingCall(person, stopPendingIntent)
            .setIsVideo(isVideo)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(if (isVideo) "Video call in progress" else "Voice call in progress")
            .setContentText("Tap to return to your call")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setStyle(style)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "End call", stopPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Active calls", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Keeps active TapChat calls visible"
                    setShowBadge(false)
                }
            )
        }
    }

    companion object {
        const val ACTION_START = "com.ava2lon.tapchat.calling.START"
        const val ACTION_STOP = "com.ava2lon.tapchat.calling.STOP"
        const val EXTRA_CALL_ID = "call_id"
        const val EXTRA_IS_VIDEO = "is_video"
        const val EXTRA_CAMERA_ACTIVE = "camera_active"
        private const val CHANNEL_ID = "tapchat_active_calls"
        private const val NOTIFICATION_ID = 5012

        fun start(context: Context, callId: UUID, isVideo: Boolean, cameraActive: Boolean = isVideo) {
            val intent = Intent(context, CallForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CALL_ID, callId.toString())
                putExtra(EXTRA_IS_VIDEO, isVideo)
                putExtra(EXTRA_CAMERA_ACTIVE, cameraActive)
            }
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CallForegroundService::class.java).setAction(ACTION_STOP))
        }
    }
}
