package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeJoinsAs
import io.github.jan.supabase.realtime.decodeLeavesAs
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.realtime.track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ConversationTypingEvent(val userId: UUID, val isTyping: Boolean)

@Serializable
data class ConversationPresencePayload(
    val userId: String,
    val onlineAtEpochMs: Long
)

@Singleton
class SupabaseConversationRealtimeDataSource @Inject constructor(
    private val provider: SupabaseClientProvider
) {
    fun observe(conversationId: UUID): Flow<Unit> = flow {
        val client = provider.client ?: throw BackendUnavailableException()
        val channel = client.realtime.channel("conversation:$conversationId") { isPrivate = true }
        try {
            channel.subscribe(blockUntilSubscribed = true)
            emit(Unit)
            emitAll(
                merge(
                    channel.broadcastFlow<JsonObject>("INSERT"),
                    channel.broadcastFlow<JsonObject>("UPDATE"),
                    channel.broadcastFlow<JsonObject>("DELETE"),
                    channel.broadcastFlow<JsonObject>("message_visibility_changed")
                ).map { Unit }
            )
        } finally {
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    fun observeTyping(conversationId: UUID): Flow<ConversationTypingEvent> = flow {
        val client = provider.client ?: throw BackendUnavailableException()
        val ownUserId = client.auth.currentSessionOrNull()?.user?.id
        val channel = client.realtime.channel("conversation:$conversationId") { isPrivate = true }
        try {
            channel.subscribe(blockUntilSubscribed = true)
            emitAll(
                channel.broadcastFlow<JsonObject>("typing").mapNotNull { payload ->
                    val userId = payload["user_id"]?.jsonPrimitive?.contentOrNull
                        ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    val isTyping = payload["is_typing"]?.jsonPrimitive?.booleanOrNull
                    if (userId == null || userId.toString() == ownUserId || isTyping == null) {
                        null
                    } else {
                        ConversationTypingEvent(userId, isTyping)
                    }
                }
            )
        } finally {
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    /**
     * Presence is scoped to the active chat screen, not a global account-online signal.
     * The suffix gives this channel its own topic while the Realtime membership policies
     * authorize the conversation UUID in segment two.
     */
    fun observePresence(conversationId: UUID): Flow<Boolean> = flow {
        val client = provider.client ?: throw BackendUnavailableException()
        val ownUserId = client.auth.currentSessionOrNull()?.user?.id
            ?: throw BackendUnavailableException()
        val channel = client.realtime.channel("conversation:$conversationId:presence") {
            isPrivate = true
        }
        val activeUserCounts = mutableMapOf<String, Int>()
        try {
            channel.subscribe(blockUntilSubscribed = true)
            channel.track(
                ConversationPresencePayload(
                    userId = ownUserId,
                    onlineAtEpochMs = System.currentTimeMillis()
                )
            )
            emitAll(
                channel.presenceChangeFlow().map { action ->
                    action.decodeJoinsAs<ConversationPresencePayload>()
                        .forEach { presence ->
                            activeUserCounts[presence.userId] =
                                (activeUserCounts[presence.userId] ?: 0) + 1
                        }
                    action.decodeLeavesAs<ConversationPresencePayload>()
                        .forEach { presence ->
                            val remaining = (activeUserCounts[presence.userId] ?: 0) - 1
                            if (remaining <= 0) {
                                activeUserCounts.remove(presence.userId)
                            } else {
                                activeUserCounts[presence.userId] = remaining
                            }
                        }
                    activeUserCounts.any { (userId, count) -> userId != ownUserId && count > 0 }
                }
            )
        } finally {
            runCatching { channel.untrack() }
            runCatching { client.realtime.removeChannel(channel) }
        }
    }

    suspend fun setTypingStatus(conversationId: UUID, isTyping: Boolean) {
        val client = provider.client ?: throw BackendUnavailableException()
        client.postgrest.rpc(
            "broadcast_typing_status",
            buildJsonObject {
                put("p_conversation_id", conversationId.toString())
                put("p_is_typing", isTyping)
            }
        )
    }
}
