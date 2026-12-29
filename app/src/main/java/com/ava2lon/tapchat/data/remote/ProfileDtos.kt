package com.ava2lon.tapchat.data.remote
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ProfileDto(
    val id: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_path") val avatarPath: String? = null,
    val about: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
data class ProfileSearchDto(
    @SerialName("profile_id") val profileId: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_path") val avatarPath: String? = null,
    val about: String? = null
)

@Serializable
data class UserSettingsDto(
    @SerialName("user_id") val userId: String,
    @SerialName("read_receipts_enabled") val readReceiptsEnabled: Boolean = true,
    @SerialName("last_seen_visibility") val lastSeenVisibility: String = "everyone",
    @SerialName("profile_photo_visibility") val profilePhotoVisibility: String = "everyone",
    @SerialName("online_visibility") val onlineVisibility: String = "everyone",
    @SerialName("notifications_enabled") val notificationsEnabled: Boolean = true,
    @SerialName("notification_preferences") val notificationPreferences: Map<String, Boolean> = emptyMap()
)

@Serializable
data class PhoneLookupRequest(val phoneNumber: String)

@Serializable
data class PhoneLookupResponse(val profiles: List<ProfileSearchDto> = emptyList())
