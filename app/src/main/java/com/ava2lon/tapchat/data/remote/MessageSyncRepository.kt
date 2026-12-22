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
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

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
                // Do not advance the inbox cursor here. A catch-up query must also
                // see incoming messages that arrived before this outgoing send.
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
        remote.forEach { persistHistoryMessage(accountId, it) }
        return remote.size
    }

    /**
     * Catch up only after the last server-history cursor. Unlike a cursor based
     * on the latest local message, this is not advanced by pending or realtime
     * writes, so an incoming message cannot be skipped by a later local send.
     */
    suspend fun syncMessagesAfter(
        accountId: String,
        conversationId: String,
        batchSize: Int = 100,
        maxPages: Int = 5
    ): Int {
        require(accountId == currentAccountId()) { "Signed-in account changed; refusing to sync another account." }
        require(conversationId.isNotBlank())
        val conversation = dao.getConversation(accountId, conversationId)
        val initialCursor = conversation?.let { local ->
            val cursorAt = local.lastSyncedAt
            val cursorId = local.lastSyncedMessageId
            if (cursorAt != null && !cursorId.isNullOrBlank()) cursorAt to cursorId else null
        } ?: return syncHistory(accountId, conversationId, limit = 50)
        var afterAt = initialCursor.first
        var afterId = initialCursor.second

        val pageSize = batchSize.coerceIn(1, 100)
        var totalSynced = 0
        var pagesSynced = 0
        while (pagesSynced < maxPages.coerceAtLeast(1)) {
            val params = Json.encodeToJsonElement(
                ListMessagesAfterParams.serializer(),
                ListMessagesAfterParams(
                    conversationId = conversationId,
                    after = Instant.ofEpochMilli(afterAt).toString(),
                    afterId = afterId,
                    limit = pageSize
                )
            ).jsonObject
            val remote = client.postgrest
                .rpc("list_messages_after", params)
                .decodeList<MessageDto>()
            if (remote.isEmpty()) break

            remote.forEach { dto ->
                persistHistoryMessage(accountId, dto)
                afterAt = Instant.parse(dto.createdAt).toEpochMilli()
                afterId = dto.id
            }
            totalSynced += remote.size
            pagesSynced++
            if (remote.size < pageSize) break
        }
        return totalSynced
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
        // Realtime events do not move the durable catch-up cursor.
        dao.upsertMessageAndRefreshConversation(dto.toEntity(accountId, "SENT"))
        return true
    }

    private suspend fun persistHistoryMessage(accountId: String, dto: MessageDto) {
        val entity = dto.toEntity(accountId, "SENT")
        dao.upsertMessageAndRefreshConversation(entity)
        dao.advanceConversationSyncCursor(
            accountId = accountId,
            conversationId = dto.conversationId,
            createdAt = entity.createdAt,
            messageId = entity.id
        )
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
        syncState = state,
        messageType = messageType,
        metadataJson = metadata.toString(),
        storagePath = metadata["storage_path"]?.jsonPrimitive?.contentOrNull,
        fileName = metadata["file_name"]?.jsonPrimitive?.contentOrNull,
        mimeType = metadata["mime_type"]?.jsonPrimitive?.contentOrNull,
        sizeBytes = metadata["size_bytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
        attachmentState = if (messageType == "text") "NONE" else "SENT"
    )
}
