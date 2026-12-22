package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import java.util.UUID

class StatusRepository(private val client: SupabaseClient) {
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

    suspend fun recordView(statusId: String) {
        val viewerId = requireSignedIn()
        client.postgrest.from("status_views").insert(
            StatusViewDto(statusId = statusId, viewerId = viewerId)
        )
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
