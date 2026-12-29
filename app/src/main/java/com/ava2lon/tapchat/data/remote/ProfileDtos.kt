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
data class PhoneLookupRequest(val phoneNumber: String)

@Serializable
data class PhoneLookupResponse(val profiles: List<ProfileSearchDto> = emptyList())
