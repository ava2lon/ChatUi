package com.ava2lon.tapchat.calling.data.remote

import com.ava2lon.tapchat.calling.domain.model.Call
import com.ava2lon.tapchat.calling.domain.model.CallConnectionState
import com.ava2lon.tapchat.calling.domain.model.CallEndReason
import com.ava2lon.tapchat.calling.domain.model.CallParticipant
import com.ava2lon.tapchat.calling.domain.model.CallParticipantStatus
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallState
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.repository.CallRepository
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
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
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Singleton
class SupabaseCallRepository @Inject constructor(
    private val provider: SupabaseClientProvider
) : CallRepository {
    override suspend fun startCall(
        conversationId: UUID,
        type: CallType,
        inviteeUserIds: List<UUID>,
        idempotencyKey: UUID
    ): Call {
        val response = invokeControl(
            buildJsonObject {
                put("action", "start")
                put("conversation_id", conversationId.toString())
                put("call_type", type.name.lowercase())
                put("invited_user_ids", kotlinx.serialization.json.buildJsonArray {
                    inviteeUserIds.distinct().forEach { add(kotlinx.serialization.json.JsonPrimitive(it.toString())) }
                })
                put("idempotency_key", idempotencyKey.toString())
            }
        )
        return getCall(UUID.fromString(response.callId))
            ?: error("Call creation succeeded but the call record was not readable.")
    }

    override suspend fun getCall(callId: UUID): Call? {
        val rows = client().postgrest.from("calls").select {
            filter { eq("id", callId.toString()) }
        }.decodeList<CallDto>()
        return rows.singleOrNull()?.toDomain()
    }

    override fun observeCall(callId: UUID): Flow<Call?> = flow {
        val client = client()
        val channel = client.realtime.channel("call:$callId") { isPrivate = true }
        try {
            channel.subscribe(blockUntilSubscribed = true)
            emit(getCall(callId))
            emitAll(channel.broadcastFlow<kotlinx.serialization.json.JsonObject>("call_state").map {
                getCall(callId)
            })
        } finally {
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    override suspend fun acceptCall(callId: UUID) {
        invokeControl(actionBody("accept", callId))
    }

    override suspend fun rejectCall(callId: UUID, reason: CallEndReason) {
        invokeControl(actionBody("reject", callId, reason.name.lowercase()))
    }

    override suspend fun cancelCall(callId: UUID) {
        invokeControl(actionBody("cancel", callId, CallEndReason.HANGUP.name.lowercase()))
    }

    override suspend fun endCall(callId: UUID, reason: CallEndReason) {
        invokeControl(actionBody("end", callId, reason.name.lowercase()))
    }

    override suspend fun updateLocalMediaState(callId: UUID, audioEnabled: Boolean, videoEnabled: Boolean) {
        invokeControl(
            buildJsonObject {
                put("action", "media_state")
                put("call_id", callId.toString())
                put("audio_enabled", audioEnabled)
                put("video_enabled", videoEnabled)
                put("event_key", UUID.randomUUID().toString())
            }
        )
    }

    override suspend fun reportConnectionState(callId: UUID, state: CallConnectionState) {
        require(state in setOf(CallConnectionState.CONNECTING, CallConnectionState.CONNECTED, CallConnectionState.DISCONNECTED, CallConnectionState.FAILED)) {
            "Only active WebRTC connection states may be reported to the backend."
        }
        invokeControl(
            buildJsonObject {
                put("action", "connection_state")
                put("call_id", callId.toString())
                put("connection_state", state.name.lowercase())
                put("event_key", UUID.randomUUID().toString())
            }
        )
    }

    override suspend fun getParticipants(callId: UUID): List<CallParticipant> {
        return client().postgrest.from("call_participants").select {
            filter { eq("call_id", callId.toString()) }
        }.decodeList<CallParticipantDto>().map(CallParticipantDto::toDomain)
    }

    private suspend fun invokeControl(body: kotlinx.serialization.json.JsonObject): CallControlResponse {
        return client().functions.invoke(function = "tapchat-call-control", body = body)
            .body<CallControlResponse>()
    }

    private fun actionBody(action: String, callId: UUID, reason: String? = null) =
        buildJsonObject {
            put("action", action)
            put("call_id", callId.toString())
            put("event_key", UUID.randomUUID().toString())
            if (reason != null) put("reason", reason)
        }

    private fun client() = provider.client ?: throw BackendUnavailableException()

    @Serializable
    private data class CallControlResponse(@SerialName("call_id") val callId: String)

    @Serializable
    private data class CallDto(
        val id: String,
        @SerialName("conversation_id") val conversationId: String? = null,
        @SerialName("call_type") val callType: String,
        @SerialName("call_scope") val callScope: String,
        @SerialName("initiated_by") val initiatedBy: String,
        val status: String,
        @SerialName("started_at") val startedAt: String? = null,
        @SerialName("answered_at") val answeredAt: String? = null,
        @SerialName("ended_at") val endedAt: String? = null,
        @SerialName("ended_reason") val endedReason: String? = null,
        @SerialName("invitation_expires_at") val invitationExpiresAt: String? = null,
        @SerialName("created_at") val createdAt: String,
        @SerialName("updated_at") val updatedAt: String
    ) {
        fun toDomain() = Call(
            id = UUID.fromString(id),
            conversationId = conversationId?.let(UUID::fromString),
            type = CallType.valueOf(callType.uppercase()),
            scope = CallScope.valueOf(callScope.uppercase()),
            initiatedBy = UUID.fromString(initiatedBy),
            state = CallState.valueOf(status.uppercase()),
            startedAt = startedAt?.let(Instant::parse),
            answeredAt = answeredAt?.let(Instant::parse),
            endedAt = endedAt?.let(Instant::parse),
            endReason = endedReason?.uppercase()?.let { runCatching { CallEndReason.valueOf(it) }.getOrNull() },
            expiresAt = invitationExpiresAt?.let(Instant::parse),
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt)
        )
    }

    @Serializable
    private data class CallParticipantDto(
        val id: String,
        @SerialName("call_id") val callId: String,
        @SerialName("user_id") val userId: String,
        @SerialName("participant_status") val participantStatus: String,
        @SerialName("joined_at") val joinedAt: String? = null,
        @SerialName("left_at") val leftAt: String? = null,
        @SerialName("audio_enabled") val audioEnabled: Boolean,
        @SerialName("video_enabled") val videoEnabled: Boolean,
        @SerialName("connection_state") val connectionState: String,
        @SerialName("created_at") val createdAt: String
    ) {
        fun toDomain() = CallParticipant(
            id = UUID.fromString(id),
            callId = UUID.fromString(callId),
            userId = UUID.fromString(userId),
            status = CallParticipantStatus.valueOf(participantStatus.uppercase()),
            joinedAt = joinedAt?.let(Instant::parse),
            leftAt = leftAt?.let(Instant::parse),
            audioEnabled = audioEnabled,
            videoEnabled = videoEnabled,
            connectionState = CallConnectionState.valueOf(connectionState.uppercase()),
            createdAt = Instant.parse(createdAt)
        )
    }
}
