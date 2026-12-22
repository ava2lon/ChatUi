package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class StatusRepository(private val client: SupabaseClient) {
    companion object {
        const val BUCKET = "status-media"
        const val MAX_MEDIA_BYTES = 50L * 1024L * 1024L
        private const val SIGNED_URL_MINUTES = 15
        val STATUS_REACTION_EMOJIS = setOf("❤️", "😂", "😮", "😢", "👏", "🔥", "👍", "🙏")
    }

    suspend fun listActiveStatuses(): List<StatusDto> {
        requireSignedIn()
        return client.postgrest.from("statuses")
            .select()
            .decodeList<StatusDto>()
            .sortedByDescending { it.createdAt }
    }

    suspend fun searchProfiles(query: String): List<ProfileDto> {
        val normalized = query.trim()
        if (normalized.length < 2) return emptyList()
        val params = Json.encodeToJsonElement(
            ProfileSearchParams.serializer(),
            ProfileSearchParams(query = normalized)
        ).jsonObject
        return client.postgrest.rpc("search_profiles", params).decodeList<ProfileDto>()
    }

    suspend fun muteStatusUser(mutedUserId: String) {
        val userId = requireSignedIn()
        require(mutedUserId.isNotBlank() && mutedUserId != userId) {
            "You cannot mute your own status updates."
        }
        client.postgrest.from("status_mutes").upsert(
            StatusMuteDto(userId = userId, mutedUserId = mutedUserId)
        ) {
            onConflict = "user_id,muted_user_id"
            ignoreDuplicates = true
        }
    }

    suspend fun unmuteStatusUser(mutedUserId: String) {
        requireSignedIn()
        require(mutedUserId.isNotBlank())
        client.postgrest.from("status_mutes").delete {
            filter { eq("muted_user_id", mutedUserId) }
        }
    }

    suspend fun listMutedStatusUsers(): List<ProfileDto> {
        requireSignedIn()
        val mutedIds = client.postgrest.from("status_mutes")
            .select()
            .decodeList<StatusMuteRecordDto>()
            .map { it.mutedUserId }
            .distinct()
        if (mutedIds.isEmpty()) return emptyList()
        return client.postgrest.from("profiles")
            .select { filter { isIn("id", mutedIds) } }
            .decodeList<ProfileDto>()
    }

    suspend fun publishTextStatus(
        text: String,
        backgroundColor: String = "#075E54",
        audience: String = "everyone",
        recipientIds: List<String> = emptyList()
    ): String {
        val content = text.trim()
        require(content.isNotEmpty()) { "Write something before publishing." }
        require(content.length <= 700) { "Status text cannot exceed 700 characters." }
        val accountId = requireSignedIn()
        val id = UUID.randomUUID().toString()
        val recipients = validateAudience(audience, recipientIds, accountId)
        client.postgrest.from("statuses").insert(
            CreateStatusDto(
                id = id,
                userId = accountId,
                contentText = content,
                backgroundColor = backgroundColor,
                audience = audience
            )
        )
        try {
            insertAudienceRecipients(id, recipients)
        } catch (error: Exception) {
            runCatching { deleteStatus(id) }
            throw error
        }
        return id
    }

    suspend fun publishMediaStatus(
        bytes: ByteArray,
        mimeType: String,
        caption: String = "",
        audience: String = "everyone",
        recipientIds: List<String> = emptyList()
    ): String {
        val accountId = requireSignedIn()
        require(bytes.isNotEmpty() && bytes.size.toLong() <= MAX_MEDIA_BYTES) {
            "Status media must be between 1 byte and 50 MB."
        }
        val extension = when (mimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "video/mp4" -> "mp4"
            "video/quicktime" -> "mov"
            "video/webm" -> "webm"
            else -> throw IllegalArgumentException("Choose a JPEG, PNG, WebP, GIF, MP4, MOV or WebM file.")
        }
        val mediaType = if (mimeType.startsWith("image/")) "image" else "video"
        val content = caption.trim()
        require(content.length <= 700) { "Status caption cannot exceed 700 characters." }
        val recipients = validateAudience(audience, recipientIds, accountId)
        val id = UUID.randomUUID().toString()
        val path = "$accountId/$id.$extension"

        // Selected-audience rows remain owner-only until the recipient allowlist is inserted.
        client.postgrest.from("statuses").insert(
            CreateMediaStatusDto(
                id = id,
                userId = accountId,
                contentText = content,
                mediaType = mediaType,
                mediaPath = path,
                audience = audience
            )
        )
        try {
            insertAudienceRecipients(id, recipients)
            client.storage.from(BUCKET).upload(path, bytes) {
                upsert = false
                contentType = ContentType.parse(mimeType)
            }
        } catch (error: Exception) {
            runCatching { deleteStatus(id) }
            throw error
        }
        return id
    }

    private fun validateAudience(audience: String, recipientIds: List<String>, accountId: String): List<String> {
        require(audience == "everyone" || audience == "selected") {
            "Choose Everyone or Selected people."
        }
        val recipients = recipientIds.filter { it.isNotBlank() && it != accountId }.distinct()
        if (audience == "selected") {
            require(recipients.isNotEmpty()) { "Select at least one person for this status." }
            require(recipients.size <= 500) { "A status can be shared with at most 500 people." }
        }
        return if (audience == "selected") recipients else emptyList()
    }

    private suspend fun insertAudienceRecipients(statusId: String, recipientIds: List<String>) {
        if (recipientIds.isEmpty()) return
        client.postgrest.from("status_audience_users").insert(
            recipientIds.map { StatusAudienceUserDto(statusId = statusId, userId = it) }
        )
    }

    suspend fun createMediaUrl(storagePath: String): String {
        requireSignedIn()
        val segments = storagePath.split('/')
        require(
            segments.size == 2 &&
                runCatching { UUID.fromString(segments[0]) }.isSuccess &&
                runCatching { UUID.fromString(segments[1].substringBeforeLast('.')) }.isSuccess &&
                segments[1].contains('.') &&
                segments[1].substringAfterLast('.') in setOf("jpg", "png", "webp", "gif", "mp4", "mov", "webm")
        ) { "Invalid status media path." }
        return client.storage.from(BUCKET).createSignedUrl(
            path = storagePath,
            expiresIn = SIGNED_URL_MINUTES.minutes
        )
    }

    suspend fun recordView(statusId: String) {
        val viewerId = requireSignedIn()
        client.postgrest.from("status_views").upsert(
            StatusViewDto(statusId = statusId, viewerId = viewerId)
        ) {
            onConflict = "status_id,viewer_id"
            ignoreDuplicates = true
        }
    }

    suspend fun listStatusViewers(statusId: String): List<StatusViewerReceiptDto> {
        requireSignedIn()
        require(statusId.isNotBlank())
        val views = client.postgrest.from("status_views")
            .select { filter { eq("status_id", statusId) } }
            .decodeList<StatusViewRecordDto>()
            .sortedByDescending { it.viewedAt }
        if (views.isEmpty()) return emptyList()

        val profiles = client.postgrest.from("profiles")
            .select { filter { isIn("id", views.map { it.viewerId }.distinct()) } }
            .decodeList<ProfileDto>()
            .associateBy { it.id }

        return views.map { view ->
            val profile = profiles[view.viewerId]
            StatusViewerReceiptDto(
                viewerId = view.viewerId,
                displayName = profile?.displayName ?: "TapChat user",
                username = profile?.username,
                viewedAt = view.viewedAt
            )
        }
    }

    suspend fun sendStatusReply(statusId: String, content: String) {
        val senderId = requireSignedIn()
        val message = content.trim()
        require(message.isNotEmpty() && message.length <= 1000) { "Reply must contain 1–1000 characters." }
        client.postgrest.from("status_replies").insert(CreateStatusReplyDto(statusId = statusId, senderId = senderId, content = message))
    }

    suspend fun listStatusReplies(statusId: String): List<StatusReplyDto> {
        requireSignedIn()
        return client.postgrest.from("status_replies").select { filter { eq("status_id", statusId) } }.decodeList<StatusReplyDto>().sortedBy { it.createdAt }
    }

    suspend fun listStatusReplyAuthors(replies: List<StatusReplyDto>): Map<String, String> {
        requireSignedIn()
        val senderIds = replies.map { it.senderId }.distinct()
        if (senderIds.isEmpty()) return emptyMap()
        return client.postgrest.from("profiles")
            .select { filter { isIn("id", senderIds) } }
            .decodeList<ProfileDto>()
            .associate { it.id to it.displayName }
    }

    suspend fun setStatusReaction(statusId: String, emoji: String) {
        val userId = requireSignedIn()
        require(emoji in STATUS_REACTION_EMOJIS) { "Unsupported status reaction." }
        client.postgrest.from("status_reactions").upsert(StatusReactionDto(statusId = statusId, userId = userId, emoji = emoji)) { onConflict = "status_id,user_id" }
    }

    suspend fun removeStatusReaction(statusId: String) {
        val userId = requireSignedIn()
        require(statusId.isNotBlank())
        client.postgrest.from("status_reactions").delete {
            filter {
                eq("status_id", statusId)
                eq("user_id", userId)
            }
        }
    }

    suspend fun listStatusReactions(statusId: String): List<StatusReactionDto> {
        requireSignedIn()
        return client.postgrest.from("status_reactions").select { filter { eq("status_id", statusId) } }.decodeList<StatusReactionDto>()
    }

    suspend fun listStatusAuthors(statuses: List<StatusDto>): Map<String, String> {
        requireSignedIn()
        val authorIds = statuses.map { it.userId }.distinct()
        if (authorIds.isEmpty()) return emptyMap()
        return client.postgrest.from("profiles")
            .select { filter { isIn("id", authorIds) } }
            .decodeList<ProfileDto>()
            .associate { it.id to it.displayName }
    }

    suspend fun deleteStatus(statusId: String) {
        val accountId = requireSignedIn()
        require(statusId.isNotBlank())
        client.postgrest.from("statuses").delete {
            filter {
                eq("id", statusId)
                eq("user_id", accountId)
            }
        }
    }

    private suspend fun requireSignedIn(): String =
        client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Your TapChat session has expired. Sign in again.")
}
