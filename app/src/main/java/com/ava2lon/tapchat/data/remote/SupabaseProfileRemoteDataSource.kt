package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.storage.storage
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupabaseProfileRemoteDataSource @Inject constructor(
    private val clientProvider: SupabaseClientProvider
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getProfile(userId: String): ProfileDto? =
        client().postgrest.from("profiles")
            .select(Columns.list("id", "username", "display_name", "avatar_path", "about", "created_at", "updated_at")) {
                filter { eq("id", userId) }
                limit(1)
            }
            .decodeSingleOrNull<ProfileDto>()

    suspend fun updateProfile(userId: String, displayName: String, about: String?) {
        client().postgrest.from("profiles").update({
            set("display_name", displayName)
            set("about", about)
        }) {
            filter { eq("id", userId) }
        }
    }

    suspend fun setUsername(username: String) {
        client().postgrest.rpc(
            function = "set_my_username",
            parameters = buildJsonObject { put("p_username", username) }
        )
    }

    suspend fun searchProfiles(query: String, limit: Int, offset: Int): List<ProfileSearchDto> =
        client().postgrest.rpc(
            function = "search_profiles_page",
            parameters = buildJsonObject {
                put("p_query", query)
                put("p_limit", limit)
                put("p_offset", offset)
            }
        ).decodeList<ProfileSearchDto>()

    suspend fun searchByPhone(phoneNumberE164: String): List<ProfileSearchDto> {
        val response = client().functions.invoke(
            function = "tapchat-phone-discovery",
            body = PhoneLookupRequest(phoneNumberE164)
        )
        return json.decodeFromString<PhoneLookupResponse>(response.bodyAsText()).profiles
    }

    suspend fun setPhoneDiscoverable(enabled: Boolean) {
        client().postgrest.rpc(
            function = "set_my_phone_discoverable",
            parameters = buildJsonObject { put("p_enabled", enabled) }
        )
    }

    suspend fun uploadAvatar(userId: String, bytes: ByteArray, mimeType: String, extension: String): String {
        val path = "$userId/${UUID.randomUUID()}.$extension"
        client().storage.from(PROFILE_IMAGE_BUCKET).upload(path, bytes) {
            upsert = false
            contentType = ContentType.parse(mimeType)
        }
        return path
    }

    suspend fun updateAvatarPath(userId: String, path: String) {
        client().postgrest.from("profiles").update({
            set("avatar_path", path)
        }) {
            filter { eq("id", userId) }
        }
    }

    suspend fun deleteAvatar(path: String) {
        client().storage.from(PROFILE_IMAGE_BUCKET).delete(path)
    }

    suspend fun createAvatarUrl(path: String): String =
        client().storage.from(PROFILE_IMAGE_BUCKET).createSignedUrl(path, 15.minutes)

    private fun client() = clientProvider.client ?: throw BackendUnavailableException()

    private companion object {
        const val PROFILE_IMAGE_BUCKET = "profile-images"
    }
}
