package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.MessageEntity
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class MessageSyncRepository(
    private val client: SupabaseClient,
    private val dao: ChatDao
) {
    suspend fun syncPending(accountId: String, batchSize: Int = 50): Int {
        require(accountId == currentAccountId()) { "Signed-in account changed; refusing to sync another account." }
        var uploaded = 0
        while (true) {
            val pending = dao.pendingMessages(accountId, batchSize.coerceIn(1, 100))
            if (pending.isEmpty()) break
            for (local in pending) {
                val params = Json.encodeToJsonElement(
                    SendMessageParams.serializer(),
                    SendMessageParams(local.conversationId, local.clientMessageId, local.body)
                ).jsonObject
                val remote = client.postgrest.rpc("send_message", params)
                    .decodeList<MessageDto>().single()
                dao.upsertMessageAndRefreshConversation(remote.toEntity(accountId, "SENT"))
                uploaded++
            }
        }
        return uploaded
    }

    suspend fun syncHistory(
        accountId: String,
        conversationId: String,
        limit: Int = 50,
        before: Long? = null,
        beforeId: String? = null
    ): Int {
        require(accountId == currentAccountId()) { "Signed-in account changed; refusing to sync another account." }
        require(conversationId.isNotBlank())
        require((before == null) == (beforeId == null)) { "History cursor timestamp and ID must be provided together." }
        val params = Json.encodeToJsonElement(
            ListMessagesParams.serializer(),
            ListMessagesParams(
                conversationId = conversationId,
                before = before?.let { Instant.ofEpochMilli(it).toString() },
                beforeId = beforeId,
                limit = limit.coerceIn(1, 100)
            )
        ).jsonObject
        val remote = client.postgrest.rpc("list_messages", params).decodeList<MessageDto>()
        remote.forEach { dao.upsertMessageAndRefreshConversation(it.toEntity(accountId, "SENT")) }
        return remote.size
    }

    suspend fun acceptRealtimeInsert(
        accountId: String,
        expectedConversationId: String,
        record: JsonObject
    ): Boolean {
        require(accountId == currentAccountId()) { "Signed-in account changed; refusing a Realtime write for another account." }
        val dto = Json.decodeFromJsonElement(MessageDto.serializer(), record)
        if (dto.id.isBlank() || dto.conversationId != expectedConversationId ||
            dto.senderId.isBlank() || dto.clientMessageId.isBlank()) return false
        // Realtime delivery is at-least-once. Room's primary key makes repeated events idempotent.
        dao.upsertMessageAndRefreshConversation(dto.toEntity(accountId, "SENT"))
        return true
    }

    private suspend fun currentAccountId(): String =
        client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Your TapChat session has expired.")

    private fun MessageDto.toEntity(accountId: String, state: String) = MessageEntity(
        id = id,
        accountId = accountId,
        conversationId = conversationId,
        senderId = senderId,
        clientMessageId = clientMessageId,
        body = body,
        createdAt = Instant.parse(createdAt).toEpochMilli(),
        editedAt = editedAt?.let { Instant.parse(it).toEpochMilli() },
        deletedAt = deletedAt?.let { Instant.parse(it).toEpochMilli() },
        syncState = state
    )
}