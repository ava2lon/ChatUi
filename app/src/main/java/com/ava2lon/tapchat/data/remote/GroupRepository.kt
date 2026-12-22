package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Authenticated group administration RPCs; the server enforces role permissions. */
class GroupRepository(private val client: SupabaseClient) {
    suspend fun listMembers(conversationId: String): List<GroupMemberDto> {
        val params = Json.encodeToJsonElement(GroupMembersParams.serializer(), GroupMembersParams(conversationId)).jsonObject
        return client.postgrest.rpc("list_group_members", params).decodeList<GroupMemberDto>()
    }

    suspend fun updateTitle(conversationId: String, title: String) {
        val normalized = title.trim()
        require(normalized.isNotEmpty() && normalized.length <= 80) { "Group name must contain 1 to 80 characters." }
        val params = Json.encodeToJsonElement(UpdateGroupTitleParams.serializer(), UpdateGroupTitleParams(conversationId, normalized)).jsonObject
        client.postgrest.rpc("update_group_title", params)
    }

    suspend fun addMembers(conversationId: String, userIds: List<String>) {
        val normalized = userIds.filter(String::isNotBlank).distinct()
        require(normalized.isNotEmpty()) { "Select at least one user to add." }
        val params = Json.encodeToJsonElement(AddGroupMembersParams.serializer(), AddGroupMembersParams(conversationId, normalized)).jsonObject
        client.postgrest.rpc("add_group_members", params)
    }

    suspend fun removeMember(conversationId: String, userId: String) {
        require(userId.isNotBlank()) { "Choose a group member." }
        val params = Json.encodeToJsonElement(RemoveGroupMemberParams.serializer(), RemoveGroupMemberParams(conversationId, userId)).jsonObject
        client.postgrest.rpc("remove_group_member", params)
    }

    suspend fun setMemberRole(conversationId: String, userId: String, role: String) {
        require(userId.isNotBlank()) { "Choose a group member." }
        require(role == "admin" || role == "member") { "Role must be admin or member." }
        val params = Json.encodeToJsonElement(SetGroupMemberRoleParams.serializer(), SetGroupMemberRoleParams(conversationId, userId, role)).jsonObject
        client.postgrest.rpc("set_group_member_role", params)
    }
}
