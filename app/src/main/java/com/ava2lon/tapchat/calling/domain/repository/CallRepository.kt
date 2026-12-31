package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.Call
import com.ava2lon.tapchat.calling.domain.model.CallEndReason
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.model.CallParticipant
import com.ava2lon.tapchat.calling.domain.model.CallConnectionState
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface CallRepository {
    suspend fun startCall(
        conversationId: UUID,
        type: CallType,
        inviteeUserIds: List<UUID>,
        idempotencyKey: UUID
    ): Call
    suspend fun getCall(callId: UUID): Call?
    fun observeCall(callId: UUID): Flow<Call?>
    suspend fun acceptCall(callId: UUID)
    suspend fun rejectCall(callId: UUID, reason: CallEndReason = CallEndReason.DECLINED)
    suspend fun cancelCall(callId: UUID)
    suspend fun endCall(callId: UUID, reason: CallEndReason = CallEndReason.HANGUP)
    suspend fun updateLocalMediaState(callId: UUID, audioEnabled: Boolean, videoEnabled: Boolean)
    suspend fun reportConnectionState(callId: UUID, state: CallConnectionState)
    suspend fun getParticipants(callId: UUID): List<CallParticipant>
}
