package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.ConversationEntity
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Remote directory operations. Conversation summaries are immediately copied
 * into Room; UI should observe Room rather than render network responses.
 */
class DirectoryRepository(
    private val client: SupabaseClient,
    private val dao: ChatDao
) {
    suspend fun currentAccountId(): String =
        client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Your TapChat session has expired. Sign in again.")

    /**
     * Search profiles by name (general discovery).
     */
    suspend fun searchProfiles(query: String): List<ProfileDto> {
        val normalized = query.trim()
        if (normalized.length < 2) return emptyList()

        val params = Json.encodeToJsonElement(
            ProfileSearchParams.serializer(),
            ProfileSearchParams(query = normalized)
        ).jsonObject

        return client.postgrest
            .rpc("search_profiles", params)
            .decodeList<ProfileDto>()
    }

    /**
     * Search profiles by phone number (WhatsApp-style discovery).
     */
    suspend fun searchProfilesByPhone(phone: String): List<ProfileDto> {
        val normalized = phone.trim()
        if (normalized.isEmpty()) return emptyList()

        val params = Json.encodeToJsonElement(
            ProfilePhoneSearchParams.serializer(),
            ProfilePhoneSearchParams(phone = normalized)
        ).jsonObject

        return client.postgrest
            .rpc("search_profiles_by_phone", params)
            .decodeList<ProfileDto>()
    }

    /**
     * Match an explicitly user-approved contact list against TapChat accounts.
     * Only normalized phone numbers are submitted; local contact names are never uploaded.
     */
    suspend fun searchProfilesByPhones(phones: List<String>): List<ProfileDto> {
        val normalized = phones.asSequence()
            .map { value -> value.filter(Char::isDigit) }
            .filter { it.length in 7..15 }
            .distinct()
            .take(500)
            .toList()
        if (normalized.isEmpty()) return emptyList()

        val params = Json.encodeToJsonElement(
            ProfilePhoneBatchSearchParams.serializer(),
            ProfilePhoneBatchSearchParams(phones = normalized)
        ).jsonObject

        return client.postgrest
            .rpc("search_profiles_by_phones", params)
            .decodeList<ProfileDto>()
    }

    /**
     * Search profiles by username (Telegram-style discovery).
     */
    suspend fun searchProfilesByUsername(username: String): List<ProfileDto> {
        val normalized = username.trim()
        if (normalized.isEmpty()) return emptyList()

        val params = Json.encodeToJsonElement(
            ProfileUsernameSearchParams.serializer(),
            ProfileUsernameSearchParams(username = normalized)
        ).jsonObject

        return client.postgrest
            .rpc("search_profiles_by_username", params)
            .decodeList<ProfileDto>()
    }

    suspend fun createDirectConversation(otherUserId: String): String {
        val accountId = currentAccountId()
        require(otherUserId.isNotBlank() && otherUserId != accountId) {
            "Choose another TapChat user."
        }

        val params = Json.encodeToJsonElement(
            ConversationCreateParams.serializer(),
            ConversationCreateParams(
                kind = "direct",
                participantIds = listOf(accountId, otherUserId)
            )
        ).jsonObject

        val result = client.postgrest
            .rpc("create_conversation_result", params)
            .decodeList<CreatedConversationDto>()
            .singleOrNull()
            ?: throw IllegalStateException("TapChat did not return the new conversation.")

        refreshConversations(accountId)
        return result.conversationId
    }

    suspend fun createGroupConversation(title: String, participantIds: List<String>): String {
        val accountId = currentAccountId()
        val normalizedTitle = title.trim()
        require(normalizedTitle.isNotEmpty() && normalizedTitle.length <= 80) {
            "Group name must contain 1 to 80 characters."
        }
        val normalizedParticipants = participantIds
            .asSequence()
            .filter { it.isNotBlank() && it != accountId }
            .distinct()
            .toList()
        require(normalizedParticipants.isNotEmpty()) {
            "Select at least one other participant."
        }
        require(normalizedParticipants.size <= 499) {
            "A group can contain at most 500 participants, including you."
        }

        val params = Json.encodeToJsonElement(
            ConversationCreateParams.serializer(),
            ConversationCreateParams(
                kind = "group",
                title = normalizedTitle,
                participantIds = normalizedParticipants
            )
        ).jsonObject

        val result = client.postgrest
            .rpc("create_conversation_result", params)
            .decodeList<CreatedConversationDto>()
            .singleOrNull()
            ?: throw IllegalStateException("TapChat did not return the new group.")

        refreshConversations(accountId)
        return result.conversationId
    }

    suspend fun markConversationRead(accountId: String, conversationId: String) {
        require(accountId == currentAccountId()) {
            "Read receipt account does not match the signed-in account."
        }
        val params = Json.encodeToJsonElement(
            MarkConversationReadParams.serializer(),
            MarkConversationReadParams(conversationId)
        ).jsonObject
        client.postgrest.rpc("mark_conversation_read", params)
        refreshConversations(accountId)
    }

    suspend fun fetchConversationReadCursors(
        accountId: String,
        conversationId: String
    ): Map<String, Long?> {
        require(accountId == currentAccountId()) {
            "Read receipt account does not match the signed-in account."
        }
        val params = Json.encodeToJsonElement(
            ListConversationReadCursorsParams.serializer(),
            ListConversationReadCursorsParams(conversationId)
        ).jsonObject
        return client.postgrest
            .rpc("list_conversation_read_cursors", params)
            .decodeList<ConversationReadCursorDto>()
            .associate { cursor ->
                cursor.userId to cursor.lastReadAt?.let { value ->
                    runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
                }
            }
    }

    suspend fun refreshConversations(accountId: String? = null) {
        val resolvedAccountId = accountId ?: currentAccountId()
        require(resolvedAccountId == currentAccountId()) {
            "Conversation refresh account does not match the signed-in account."
        }

        val remoteConversations = client.postgrest
            .rpc("list_my_conversations")
            .decodeList<ConversationSummaryDto>()

        remoteConversations.forEach { remote ->
            val updatedAt = runCatching {
                Instant.parse(remote.updatedAt).toEpochMilli()
            }.getOrDefault(System.currentTimeMillis())
            val lastReadAt = remote.lastReadAt?.let { value ->
                runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            }

            dao.upsertConversationPreservingLocalPreview(
                ConversationEntity(
                    id = remote.id,
                    accountId = resolvedAccountId,
                    title = remote.title,
                    kind = remote.kind,
                    updatedAt = updatedAt,
                    unreadCount = remote.unreadCount.coerceAtLeast(0),
                    lastReadAt = lastReadAt
                )
            )
        }
    }
}
