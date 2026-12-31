package com.ava2lon.tapchat.calling.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.ava2lon.tapchat.calling.domain.model.CallInvite
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallState
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.repository.CallNotificationRepository
import com.ava2lon.tapchat.calling.domain.repository.CallRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import dagger.hilt.android.AndroidEntryPoint
import io.github.jan.supabase.auth.auth
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@AndroidEntryPoint
class TapChatFirebaseMessagingService : FirebaseMessagingService() {
    @Inject lateinit var tokenCoordinator: PushTokenRegistrationCoordinator
    @Inject lateinit var callRepository: CallRepository
    @Inject lateinit var notificationRepository: CallNotificationRepository
    @Inject lateinit var supabaseProvider: SupabaseClientProvider

    override fun onNewToken(token: String) {
        tokenCoordinator.register(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        when (message.data["type"]) {
            "tapchat_call_invite" -> handleCallInvite(message.data)
            "tapchat_missed_call" -> message.data["call_id"]?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()?.let { callId ->
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        notificationRepository.showMissedCall(callId)
                    }
                }
            }
        }
    }

    private fun handleCallInvite(data: Map<String, String>) {
        val callId = data["call_id"]?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
        val callerId = data["caller_id"]?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
        val conversationId = data["conversation_id"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val type = data["call_type"]?.uppercase()?.let { runCatching { CallType.valueOf(it) }.getOrNull() } ?: return
        val expiresAt = data["expires_at"]?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return
        if (expiresAt <= Instant.now() || conversationId == null) return

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val client = supabaseProvider.client ?: return@launch
            val userId = client.auth.currentSessionOrNull()?.user?.id?.let {
                runCatching { UUID.fromString(it) }.getOrNull()
            } ?: return@launch
            val call = runCatching { callRepository.getCall(callId) }.getOrNull() ?: return@launch
            if (call.state != CallState.RINGING || call.expiresAt?.isAfter(Instant.now()) != true) return@launch
            val participant = runCatching { callRepository.getParticipants(callId) }
                .getOrNull()?.firstOrNull { it.userId == userId } ?: return@launch
            if (participant.status.name !in setOf("RINGING", "INVITED")) return@launch
            notificationRepository.showIncomingCall(
                CallInvite(
                    callId = callId,
                    callerId = callerId,
                    conversationId = conversationId,
                    type = type,
                    scope = call.scope,
                    expiresAt = expiresAt
                )
            )
        }
    }
}
