package com.ava2lon.tapchat.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GroupMembersParams(@SerialName("p_conversation_id") val conversationId: String)

@Serializable
data class GroupMemberDto(
    @SerialName("user_id") val userId: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String,
    val role: String,
    @SerialName("joined_at") val joinedAt: String
)

@Serializable
data class UpdateGroupTitleParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_title") val title: String
)

@Serializable
data class AddGroupMembersParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_user_ids") val userIds: List<String>
)

@Serializable
data class RemoveGroupMemberParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_user_id") val userId: String
)

@Serializable
data class SetGroupMemberRoleParams(
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_user_id") val userId: String,
    @SerialName("p_role") val role: String
)
