package com.ava2lon.tapchat.calling.domain.model

import java.time.Instant
import java.util.UUID

enum class CallType { VOICE, VIDEO }
enum class CallScope { DIRECT, GROUP }
enum class CallState {
    IDLE, INITIATING, RINGING, CONNECTING, CONNECTED, RECONNECTING,
    ENDED, REJECTED, MISSED, FAILED, CANCELLED
}
enum class CallParticipantStatus {
    INVITED, RINGING, ACCEPTED, JOINED, LEFT, REJECTED, MISSED, FAILED, REMOVED
}
enum class CallConnectionState { NEW, CONNECTING, CONNECTED, DISCONNECTED, FAILED, CLOSED }
enum class CallEndReason {
    HANGUP, DECLINED, NO_ANSWER, BUSY, NETWORK, PERMISSION_DENIED,
    SERVER_ERROR, PARTICIPANT_REMOVED, PRIVACY_RESTRICTION, UNKNOWN
}

data class Call(
    val id: UUID,
    val conversationId: UUID?,
    val type: CallType,
    val scope: CallScope,
    val initiatedBy: UUID,
    val state: CallState,
    val startedAt: Instant? = null,
    val answeredAt: Instant? = null,
    val endedAt: Instant? = null,
    val endReason: CallEndReason? = null,
    val expiresAt: Instant? = null,
    val createdAt: Instant,
    val updatedAt: Instant
)

data class CallParticipant(
    val id: UUID,
    val callId: UUID,
    val userId: UUID,
    val status: CallParticipantStatus,
    val joinedAt: Instant? = null,
    val leftAt: Instant? = null,
    val audioEnabled: Boolean = true,
    val videoEnabled: Boolean = false,
    val connectionState: CallConnectionState = CallConnectionState.NEW,
    val createdAt: Instant
)

data class CallEvent(
    val id: UUID,
    val callId: UUID,
    val actorId: UUID?,
    val eventType: String,
    val metadata: Map<String, String>,
    val createdAt: Instant
)

data class IceServer(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null
)

data class CallInvite(
    val callId: UUID,
    val callerId: UUID,
    val conversationId: UUID,
    val type: CallType,
    val scope: CallScope,
    val expiresAt: Instant,
    val callerName: String? = null,
    val callerAvatarPath: String? = null
)
