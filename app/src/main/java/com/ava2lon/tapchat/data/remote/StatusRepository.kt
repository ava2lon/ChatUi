package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

class StatusRepository(private val client: SupabaseClient) {
    companion object {
        const val BUCKET = "status-media"
        const val MAX_MEDIA_BYTES = 50L * 1024L * 1024L
        private const val SIGNED_URL_MINUTES = 15
    }

    suspend fun listActiveStatuses(): List<StatusDto> {
        requireSignedIn()
        return client.postgrest.from("statuses")
            .select()
            .decodeList<StatusDto>()
            .sortedByDescending { it.createdAt }
    }

    suspend fun publishTextStatus(text: String, backgroundColor: String = "#075E54"): String {
        val content = text.trim()
        require(content.isNotEmpty()) { "Write something before publishing." }
        require(content.length <= 700) { "Status text cannot exceed 700 characters." }
        val accountId = requireSignedIn()
        val id = UUID.randomUUID().toString()
        client.postgrest.from("statuses").insert(
            CreateStatusDto(
                id = id,
                userId = accountId,
                contentText = content,
                backgroundColor = backgroundColor
            )
        )
        return id
    }

    suspend fun publishMediaStatus(
        bytes: ByteArray,
        mimeType: String,
        caption: String = ""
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
        val id = UUID.randomUUID().toString()
        val path = "$accountId/$id.$extension"

        // The Storage INSERT policy verifies the matching status row, so create
        // the metadata first and remove it again if the object upload fails.
        client.postgrest.from("statuses").insert(
            CreateMediaStatusDto(
                id = id,
                userId = accountId,
                contentText = content,
                mediaType = mediaType,
                mediaPath = path
            )
        )
        try {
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
