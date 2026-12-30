package com.ava2lon.tapchat.calling.data.local

import com.ava2lon.tapchat.calling.domain.model.Call
import com.ava2lon.tapchat.calling.domain.model.CallEndReason
import com.ava2lon.tapchat.calling.domain.model.CallParticipant
import com.ava2lon.tapchat.calling.domain.model.CallParticipantStatus
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallState
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.model.CallConnectionState
import com.ava2lon.tapchat.calling.domain.repository.CallHistoryRepository
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.database.CallDao
import com.ava2lon.tapchat.database.CallEntity
import com.ava2lon.tapchat.database.CallEventDao
import com.ava2lon.tapchat.database.CallEventEntity
import com.ava2lon.tapchat.database.CallParticipantDao
import com.ava2lon.tapchat.database.CallParticipantEntity
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Singleton
class CallHistoryRepositoryImpl @Inject constructor(
    private val provider: SupabaseClientProvider,
    private val callDao: CallDao,
    private val participantDao: CallParticipantDao,
    private val eventDao: CallEventDao
) : CallHistoryRepository {
    override fun observeHistory(limit: Int): Flow<List<Call>> {
        require(limit in 1..500)
        return accountIdFlow().flatMapLatest { accountId ->
            callDao.observeHistory(accountId, limit).map { rows -> rows.map(CallEntity::toDomain) }
        }
    }

    override suspend fun syncHistory() {
        val accountId = currentAccountId()
        val client = client()
        val calls = client.postgrest.from("calls").select {
            filter { eq("initiated_by", accountId.toString()) }
        }.decodeList<CallDto>()

        // RLS exposes calls for all participants, not only the initiator. Query participant
        // call IDs separately, then union with initiated calls without broadening authorization.
        val participantRows = client.postgrest.from("call_participants").select {
            filter { eq("user_id", accountId.toString()) }
        }.decodeList<ParticipantDto>()
        val callIds = (calls.map { it.id } + participantRows.map { it.callId }).distinct()
        if (callIds.isEmpty()) return

        val visibleCalls = client.postgrest.from("calls").select {
            filter { isIn("id", callIds) }
        }.decodeList<CallDto>()
        callDao.upsertAll(visibleCalls.map { it.toEntity(accountId) })

        val participants = client.postgrest.from("call_participants").select {
            filter { isIn("call_id", callIds) }
        }.decodeList<ParticipantDto>()
        participantDao.upsertAll(participants.map(ParticipantDto::toEntity))

        val events = client.postgrest.from("call_events").select {
            filter { isIn("call_id", callIds) }
        }.decodeList<EventDto>()
        eventDao.insertAllIfAbsent(events.map(EventDto::toEntity))
    }

    override suspend fun getCall(callId: UUID): Call? =
        callDao.getById(currentAccountId(), callId)?.toDomain()

    private fun accountIdFlow(): Flow<UUID> = kotlinx.coroutines.flow.flow {
        emit(currentAccountId())
    }

    private suspend fun currentAccountId(): UUID {
        val id = client().auth.currentSessionOrNull()?.user?.id
            ?: throw BackendUnavailableException()
        return UUID.fromString(id)
    }

    private fun client() = provider.client ?: throw BackendUnavailableException()

    private fun CallEntity.toDomain() = Call(
        id = id,
        conversationId = conversationId,
        type = CallType.valueOf(callType.uppercase()),
        scope = CallScope.valueOf(callScope.uppercase()),
        initiatedBy = initiatedBy,
        state = CallState.valueOf(status.uppercase()),
        startedAt = startedAt,
        answeredAt = answeredAt,
        endedAt = endedAt,
        endReason = endedReason?.uppercase()?.let { runCatching { CallEndReason.valueOf(it) }.getOrNull() },
        createdAt = createdAt,
        updatedAt = updatedAt
    )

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
        @SerialName("created_at") val createdAt: String,
        @SerialName("updated_at") val updatedAt: String
    ) {
        fun toEntity(accountId: UUID) = CallEntity(
            id = UUID.fromString(id),
            accountId = accountId,
            conversationId = conversationId?.let(UUID::fromString),
            callType = callType,
            callScope = callScope,
            initiatedBy = UUID.fromString(initiatedBy),
            status = status,
            startedAt = startedAt?.let(Instant::parse),
            answeredAt = answeredAt?.let(Instant::parse),
            endedAt = endedAt?.let(Instant::parse),
            endedReason = endedReason,
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt)
        )
    }

    @Serializable
    private data class ParticipantDto(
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
        fun toEntity() = CallParticipantEntity(
            id = UUID.fromString(id),
            callId = UUID.fromString(callId),
            userId = UUID.fromString(userId),
            participantStatus = participantStatus,
            joinedAt = joinedAt?.let(Instant::parse),
            leftAt = leftAt?.let(Instant::parse),
            audioEnabled = audioEnabled,
            videoEnabled = videoEnabled,
            connectionState = connectionState,
            createdAt = Instant.parse(createdAt)
        )
    }

    @Serializable
    private data class EventDto(
        val id: String,
        @SerialName("call_id") val callId: String,
        @SerialName("actor_id") val actorId: String? = null,
        @SerialName("event_type") val eventType: String,
        val metadata: kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {},
        @SerialName("created_at") val createdAt: String
    ) {
        fun toEntity() = CallEventEntity(
            id = UUID.fromString(id),
            callId = UUID.fromString(callId),
            actorId = actorId?.let(UUID::fromString),
            eventType = eventType,
            metadataJson = metadata.toString(),
            createdAt = Instant.parse(createdAt)
        )
    }
}
