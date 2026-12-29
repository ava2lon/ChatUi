package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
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
) : ProfileRemoteDataSource {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun getProfile(userId: String): ProfileDto? =
        client().postgrest.from("profiles")
            .select(Columns.list("id", "username", "display_name", "avatar_path", "about", "created_at", "updated_at")) {
                filter { eq("id", userId) }
                limit(1)
            }.decodeSingleOrNull<ProfileDto>()

    override suspend fun updateProfile(userId: String, displayName: String, about: String?) {
        client().postgrest.from("profiles").update({
            set("display_name", displayName)
            set("about", about)
        }) { filter { eq("id", userId) } }
        val saved = getProfile(userId) ?: throw IllegalStateException("Profile update was not persisted.")
        check(saved.displayName == displayName && saved.about == about) { "Profile update was not persisted." }
    }

    override suspend fun setUsername(username: String) {
        val saved = client().postgrest.rpc("set_my_username", buildJsonObject { put("p_username", username) })
            .decodeAs<String>()
        check(saved == username) { "Username update was not persisted." }
    }

    override suspend fun searchProfiles(query: String, limit: Int, offset: Int): List<ProfileSearchDto> =
        client().postgrest.rpc("search_profiles_page", buildJsonObject {
            put("p_query", query)
            put("p_limit", limit)
            put("p_offset", offset)
        }).decodeList<ProfileSearchDto>()

    override suspend fun searchByPhone(phoneNumberE164: String): List<ProfileSearchDto> {
        val response = client().functions.invoke("tapchat-phone-discovery", PhoneLookupRequest(phoneNumberE164))
        return json.decodeFromString<PhoneLookupResponse>(response.bodyAsText()).profiles
    }

    override suspend fun getPhoneDiscoverable(): Boolean =
        client().postgrest.rpc("get_my_phone_discoverable").decodeAs<Boolean>()

    override suspend fun setPhoneDiscoverable(enabled: Boolean) {
        client().postgrest.rpc("set_my_phone_discoverable", buildJsonObject { put("p_enabled", enabled) })
        check(getPhoneDiscoverable() == enabled) { "Phone discovery preference was not persisted." }
    }

    override suspend fun getPrivacySettings(userId: String): PrivacySettingsModel {
        val dto = client().postgrest.from("user_settings")
            .select(Columns.list(
                "user_id", "read_receipts_enabled", "last_seen_visibility",
                "profile_photo_visibility", "online_visibility", "notifications_enabled",
                "notification_preferences"
            )) {
                filter { eq("user_id", userId) }
                limit(1)
            }.decodeSingleOrNull<UserSettingsDto>() ?: throw IllegalStateException("Privacy settings record is missing.")
        return dto.toDomain()
    }

    override suspend fun updatePrivacySettings(userId: String, settings: PrivacySettingsModel) {
        client().postgrest.from("user_settings").update({
            set("read_receipts_enabled", settings.readReceiptsEnabled)
            set("last_seen_visibility", if (settings.lastSeenVisible) "everyone" else "nobody")
            set("profile_photo_visibility", if (settings.profilePhotoVisible) "everyone" else "nobody")
            set("online_visibility", if (settings.onlineVisible) "everyone" else "nobody")
            set("notifications_enabled", settings.notificationsEnabled)
            set("notification_preferences", settings.notificationPreferences)
        }) { filter { eq("user_id", userId) } }
        check(getPrivacySettings(userId) == settings) { "Privacy settings update was not persisted." }
    }

    override suspend fun uploadAvatar(userId: String, bytes: ByteArray, mimeType: String, extension: String): String {
        val path = "$userId/${UUID.randomUUID()}.$extension"
        client().storage.from(PROFILE_IMAGE_BUCKET).upload(path, bytes) {
            upsert = false
            contentType = ContentType.parse(mimeType)
        }
        return path
    }

    override suspend fun updateAvatarPath(userId: String, path: String) {
        client().postgrest.from("profiles").update({ set("avatar_path", path) }) {
            filter { eq("id", userId) }
        }
        val saved = getProfile(userId) ?: throw IllegalStateException("Profile photo update was not persisted.")
        check(saved.avatarPath == path) { "Profile photo update was not persisted." }
    }

    override suspend fun deleteAvatar(path: String) {
        client().storage.from(PROFILE_IMAGE_BUCKET).delete(path)
    }

    override suspend fun createAvatarUrl(path: String): String =
        client().storage.from(PROFILE_IMAGE_BUCKET).createSignedUrl(path, 15.minutes)

    private fun UserSettingsDto.toDomain() = PrivacySettingsModel(
        readReceiptsEnabled = readReceiptsEnabled,
        lastSeenVisible = lastSeenVisibility == "everyone",
        profilePhotoVisible = profilePhotoVisibility == "everyone",
        onlineVisible = onlineVisibility == "everyone",
        notificationsEnabled = notificationsEnabled,
        notificationPreferences = notificationPreferences
    )

    private fun client() = clientProvider.client ?: throw BackendUnavailableException()
    private companion object { const val PROFILE_IMAGE_BUCKET = "profile-images" }
}
