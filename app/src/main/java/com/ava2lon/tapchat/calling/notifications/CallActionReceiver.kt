package com.ava2lon.tapchat.calling.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.ava2lon.tapchat.MainActivity
import com.ava2lon.tapchat.calling.domain.model.CallEndReason
import com.ava2lon.tapchat.calling.domain.repository.CallNotificationRepository
import com.ava2lon.tapchat.calling.domain.session.CallSessionCoordinator
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@AndroidEntryPoint
class CallActionReceiver : BroadcastReceiver() {
    @Inject lateinit var notificationRepository: CallNotificationRepository
    @Inject lateinit var callSessionCoordinator: CallSessionCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        val callId = intent.getStringExtra(AndroidCallNotificationRepository.EXTRA_CALL_ID)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_ACCEPT -> {
                        val open = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(AndroidCallNotificationRepository.EXTRA_CALL_ID, callId.toString())
                        }
                        ContextCompat.startActivity(context, open, null)
                    }
                    ACTION_END -> {
                        callSessionCoordinator.endCall(callId)
                    }
                    ACTION_REJECT -> {
                        notificationRepository.cancelCallNotification(callId)
                        notificationRepository.cancelCallNotification(callId)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ACCEPT = "com.ava2lon.tapchat.calling.ACCEPT"
        const val ACTION_REJECT = "com.ava2lon.tapchat.calling.REJECT"
        const val ACTION_END = "com.ava2lon.tapchat.calling.END"
    }
}
