package com.ava2lon.tapchat.calling.data.remote

import com.ava2lon.tapchat.calling.domain.model.CallInvite
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallSignal
import com.ava2lon.tapchat.calling.domain.model.CallSignalDraft
import com.ava2lon.tapchat.calling.domain.model.CallSignalType
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.repository.CallSignalingRepository
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import io.ktor.client.call.body
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Singleton
class SupabaseCallSignalingRepository @Inject constructor(
    private val provider: SupabaseClientProvider,
    private val deviceIdProvider: CallDeviceIdProvider
) : CallSignalingRepository {
    override fun observeCall(callId: UUID): Flow<CallSignal> = flow {
        val client = client()
        val channel = client.realtime.channel("call:$callId") { isPrivate = true }
        try {
            channel.subscribe(blockUntilSubscribed = true)
            emitAll(channel.broadcastFlow<JsonObject>("signal").mapNotNull(::decodeSignal))
        } finally {
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    override fun observeIncomingInvites(): Flow<CallInvite> = flow {
        val client = client()
        val userId = client.auth.currentSessionOrNull()?.user?.id
            ?: throw BackendUnavailableException()
        val channel = client.realtime.channel("user:$userId:calls") { isPrivate = true }
        try {
            channel.subscribe(blockUntilSubscribed = true)
            emitAll(channel.broadcastFlow<JsonObject>("call_invite").mapNotNull(::decodeInvite))
        } finally {
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    override suspend fun send(signal: CallSignalDraft) {
        require(signal.type in setOf(
            CallSignalType.SDP_OFFER,
            CallSignalType.SDP_ANSWER,
            CallSignalType.ICE_CANDIDATE,
            CallSignalType.ICE_RESTART
        )) { "Only ephemeral SDP and ICE signals use the signaling endpoint." }
        require(signal.sdp == null || signal.sdp.length <= MAX_SDP_CHARS) { "SDP payload exceeds the signaling limit." }
        require(signal.candidate == null || signal.candidate.length <= MAX_CANDIDATE_CHARS) { "ICE candidate exceeds the signaling limit." }
        require(signal.type !in setOf(CallSignalType.SDP_OFFER, CallSignalType.SDP_ANSWER) || !signal.sdp.isNullOrBlank()) {
            "SDP offer and answer payloads are required."
        }
        require(signal.type != CallSignalType.ICE_CANDIDATE || !signal.candidate.isNullOrBlank()) {
            "ICE candidate payload is required."
        }

        client().functions.invoke(
            function = "tapchat-call-signaling",
            body = buildJsonObject {
                put("call_id", signal.callId.toString())
                put("event_id", signal.eventId.toString())
                put("device_id", deviceIdProvider.getOrCreate().toString())
                put("protocol_version", signal.protocolVersion)
                put("type", signal.type.toWireValue())
                put("sdp", signal.sdp)
                put("candidate", signal.candidate)
                put("sdp_mid", signal.sdpMid)
                put("sdp_mline_index", signal.sdpMLineIndex)
                put("audio_enabled", signal.audioEnabled)
                put("video_enabled", signal.videoEnabled)
            }
        )
    }

    private fun decodeSignal(payload: JsonObject): CallSignal? = runCatching {
        CallSignal(
            callId = UUID.fromString(payload.string("call_id")),
            eventId = UUID.fromString(payload.string("event_id")),
            actorId = UUID.fromString(payload.string("actor_id")),
            deviceId = UUID.fromString(payload.string("device_id")),
            sequence = payload.long("sequence") ?: error("Missing signal sequence."),
            protocolVersion = payload.int("protocol_version") ?: 1,
            type = CallSignalType.valueOf(payload.string("type").uppercase().replace('-', '_')),
            sdp = payload.stringOrNull("sdp"),
            candidate = payload.stringOrNull("candidate"),
            sdpMid = payload.stringOrNull("sdp_mid"),
            sdpMLineIndex = payload.int("sdp_mline_index"),
            audioEnabled = payload.boolean("audio_enabled"),
            videoEnabled = payload.boolean("video_enabled")
        )
    }.getOrNull()

    private fun decodeInvite(payload: JsonObject): CallInvite? = runCatching {
        CallInvite(
            callId = UUID.fromString(payload.string("call_id")),
            callerId = UUID.fromString(payload.string("caller_id")),
            conversationId = UUID.fromString(payload.string("conversation_id")),
            type = CallType.valueOf(payload.string("call_type").uppercase()),
            scope = CallScope.valueOf(payload.string("call_scope").uppercase()),
            expiresAt = Instant.parse(payload.string("expires_at")),
            callerName = payload.stringOrNull("caller_name"),
            callerAvatarPath = payload.stringOrNull("caller_avatar_path")
        )
    }.getOrNull()

    private fun client() = provider.client ?: throw BackendUnavailableException()

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull
        ?: error("Missing $key")
    private fun JsonObject.stringOrNull(key: String) = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.long(key: String) = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.boolean(key: String) = this[key]?.jsonPrimitive?.booleanOrNull

    private fun CallSignalType.toWireValue() = when (this) {
        CallSignalType.SDP_OFFER -> "sdp_offer"
        CallSignalType.SDP_ANSWER -> "sdp_answer"
        CallSignalType.ICE_CANDIDATE -> "ice_candidate"
        CallSignalType.ICE_RESTART -> "ice_restart"
        else -> error("Unsupported ephemeral signaling type.")
    }

    private companion object {
        const val MAX_SDP_CHARS = 128_000
        const val MAX_CANDIDATE_CHARS = 4_096
    }
}
