package com.ava2lon.tapchat.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ProfileSearchParams(
    @SerialName("p_query") val query: String,
    @SerialName("p_limit") val limit: Int = 25
)

@Serializable
data class ProfilePhoneSearchParams(
    @SerialName("p_phone") val phone: String,
    @SerialName("p_limit") val limit: Int = 25
)

@Serializable
data class ProfileUsernameSearchParams(
    @SerialName("p_username") val username: String,
    @SerialName("p_limit") val limit: Int = 25
)

@Serializable
data class ProfileDto(
    val id: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_path") val avatarPath: String? = null,
    @SerialName("phone_number") val phoneNumber: String? = null
)

@Serializable
data class ConversationCreateParams(
    @SerialName("p_kind") val kind: String,
    @SerialName("p_title") val title: String? = null,
    @SerialName("p_participant_ids") val participantIds: List<String>
)

@Serializable
data class CreatedConversationDto(
    @SerialName("conversation_id") val conversationId: String
)

@Serializable
data class MarkConversationReadParams(
    @SerialName("p_conversation_id") val conversationId: String
)

@Serializable
data class ListConversationReadCursorsParams(
    @SerialName("p_conversation_id") val conversationId: String
)

@Serializable
data class ConversationReadCursorDto(
    @SerialName("user_id") val userId: String,
    @SerialName("last_read_at") val lastReadAt: String? = null
)

@Serializable
data class ConversationSummaryDto(
    val id: String,
    val kind: String,
    val title: String? = null,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("unread_count") val unreadCount: Int = 0,
    @SerialName("last_read_at") val lastReadAt: String? = null
)

@Serializable
data class ProfilePhoneBatchSearchParams(
    @SerialName("p_phones") val phones: List<String>,
    @SerialName("p_limit") val limit: Int = 100
)
