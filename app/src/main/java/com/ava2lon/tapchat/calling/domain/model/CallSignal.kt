package com.ava2lon.tapchat.calling.domain.model

import java.util.UUID

enum class CallSignalType {
    INVITE, RINGING, ACCEPT, REJECT, CANCEL, END, JOIN, LEAVE,
    SDP_OFFER, SDP_ANSWER, ICE_CANDIDATE, ICE_RESTART, PARTICIPANT_STATE
}

/** Server-attributed signal received from a private Realtime channel. */
data class CallSignal(
    val callId: UUID,
    val eventId: UUID,
    val actorId: UUID,
    val deviceId: UUID,
    val sequence: Long,
    val protocolVersion: Int,
    val type: CallSignalType,
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null,
    val audioEnabled: Boolean? = null,
    val videoEnabled: Boolean? = null
)

/** Outbound request. Actor identity and sequence are assigned by the trusted backend. */
data class CallSignalDraft(
    val callId: UUID,
    val eventId: UUID,
    val protocolVersion: Int = 1,
    val type: CallSignalType,
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null,
    val audioEnabled: Boolean? = null,
    val videoEnabled: Boolean? = null
)

sealed interface WebRtcEvent {
    data object Connecting : WebRtcEvent
    data object Connected : WebRtcEvent
    data object Reconnecting : WebRtcEvent
    data object VideoUnavailable : WebRtcEvent
    data class Failed(val reason: String) : WebRtcEvent
    data class IceCandidateDiscovered(
        val candidate: String,
        val sdpMid: String?,
        val sdpMLineIndex: Int
    ) : WebRtcEvent
    data class RemoteSdpReceived(val sdp: String, val isOffer: Boolean) : WebRtcEvent
    data class NetworkQualityChanged(val rttMs: Int?, val packetLossPercent: Double?) : WebRtcEvent
}
