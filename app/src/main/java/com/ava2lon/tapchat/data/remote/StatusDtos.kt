package com.ava2lon.tapchat.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StatusDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("content_text") val contentText: String? = null,
    @SerialName("media_type") val mediaType: String,
    @SerialName("media_path") val mediaPath: String? = null,
    @SerialName("background_color") val backgroundColor: String = "#075E54",
    val audience: String = "everyone",
    @SerialName("created_at") val createdAt: String,
    @SerialName("expires_at") val expiresAt: String
)

@Serializable
data class CreateStatusDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("content_text") val contentText: String,
    @SerialName("media_type") val mediaType: String = "text",
    @SerialName("background_color") val backgroundColor: String = "#075E54",
    val audience: String = "everyone"
)

@Serializable
data class StatusViewDto(
    @SerialName("status_id") val statusId: String,
    @SerialName("viewer_id") val viewerId: String
)

@Serializable
data class CreateMediaStatusDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("content_text") val contentText: String,
    @SerialName("media_type") val mediaType: String,
    @SerialName("media_path") val mediaPath: String,
    val audience: String = "everyone"
)

@Serializable
data class StatusAudienceUserDto(
    @SerialName("status_id") val statusId: String,
    @SerialName("user_id") val userId: String
)

@Serializable
data class StatusMuteDto(
    @SerialName("user_id") val userId: String,
    @SerialName("muted_user_id") val mutedUserId: String
)

@Serializable
data class StatusMuteRecordDto(
    @SerialName("muted_user_id") val mutedUserId: String
)

@Serializable
data class StatusViewRecordDto(
    @SerialName("status_id") val statusId: String,
    @SerialName("viewer_id") val viewerId: String,
    @SerialName("viewed_at") val viewedAt: String
)

data class StatusViewerReceiptDto(
    val viewerId: String,
    val displayName: String,
    val username: String?,
    val viewedAt: String
)

@Serializable
data class CreateStatusReplyDto(@SerialName("status_id") val statusId: String, @SerialName("sender_id") val senderId: String, val content: String)

@Serializable
data class StatusReplyDto(val id: String, @SerialName("status_id") val statusId: String, @SerialName("sender_id") val senderId: String, val content: String, @SerialName("created_at") val createdAt: String)

@Serializable
data class StatusReactionDto(@SerialName("status_id") val statusId: String, @SerialName("user_id") val userId: String, val emoji: String, @SerialName("created_at") val createdAt: String? = null)