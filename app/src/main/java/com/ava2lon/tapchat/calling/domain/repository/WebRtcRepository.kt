package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.model.IceServer
import com.ava2lon.tapchat.calling.domain.model.WebRtcEvent
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface WebRtcRepository {
    fun observeEvents(callId: UUID): Flow<WebRtcEvent>
    suspend fun createSession(callId: UUID, callType: CallType, iceServers: List<IceServer>)
    suspend fun createOffer(callId: UUID)
    suspend fun acceptOffer(callId: UUID, sdp: String)
    suspend fun acceptAnswer(callId: UUID, sdp: String)
    suspend fun addIceCandidate(callId: UUID, candidate: String, sdpMid: String?, sdpMLineIndex: Int)
    suspend fun restartIce(callId: UUID)
    suspend fun setMicrophoneEnabled(callId: UUID, enabled: Boolean)
    suspend fun setCameraEnabled(callId: UUID, enabled: Boolean)
    suspend fun switchCamera(callId: UUID)
    suspend fun closeSession(callId: UUID)
}
