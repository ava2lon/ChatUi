package com.ava2lon.tapchat.data.remote
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.add
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
@Serializable
data class MyConversationDto(
 @SerialName("id") val id: String,
 @SerialName("kind") val kind: String,
 @SerialName("title") val title: String? = null,
 @SerialName("updated_at") val updatedAt: String,
 @SerialName("unread_count") val unreadCount: Int = 0,
 @SerialName("last_read_at") val lastReadAt: String? = null
)

@Serializable
data class GroupMemberDto(
 @SerialName("user_id") val userId: String,
 val username: String? = null,
 @SerialName("display_name") val displayName: String? = null,
 val role: String,
 @SerialName("joined_at") val joinedAt: String
)

interface ConversationRemoteDataSource {\n suspend fun listMyConversations():List<MyConversationDto>
 suspend fun listGroupMembers(conversationId:UUID):List<GroupMemberDto>
 suspend fun startDirectConversation(otherUserId:UUID):UUID
 suspend fun createGroupConversation(title:String,description:String?,memberIds:List<UUID>):UUID
 suspend fun addGroupMember(conversationId:UUID,userId:UUID)
 suspend fun removeGroupMember(conversationId:UUID,userId:UUID)
 suspend fun setGroupMemberAdmin(conversationId:UUID,userId:UUID,isAdmin:Boolean)
 suspend fun updateGroupMetadata(conversationId:UUID,title:String,description:String?,avatarUrl:String?)
 suspend fun leaveGroup(conversationId:UUID)
 suspend fun transferGroupOwnership(conversationId:UUID,newOwnerId:UUID)
 suspend fun markAsRead(conversationId:UUID)
}
@Singleton
class SupabaseConversationRemoteDataSource @Inject constructor(private val provider:SupabaseClientProvider):ConversationRemoteDataSource {
 private fun client()=provider.client?:throw BackendUnavailableException()
 override suspend fun listMyConversations():List<MyConversationDto> =
  client().postgrest.rpc("list_my_conversations").decodeList()
 override suspend fun listGroupMembers(conversationId:UUID):List<GroupMemberDto> =
  client().postgrest.rpc("list_group_members",buildJsonObject{put("p_conversation_id",conversationId.toString())}).decodeList()
 override suspend fun startDirectConversation(otherUserId:UUID):UUID=UUID.fromString(client().postgrest.rpc("start_direct_conversation",buildJsonObject{put("p_other_user_id",otherUserId.toString())}).decodeSingle<String>())
 override suspend fun createGroupConversation(title:String,description:String?,memberIds:List<UUID>):UUID {
  val result=client().postgrest.rpc("create_group_conversation",buildJsonObject {
   put("p_title",title);put("p_description",description);put("p_member_ids",buildJsonArray{memberIds.forEach{add(it.toString())}})
  }).decodeSingle<String>()
  return UUID.fromString(result)
 }
 override suspend fun addGroupMember(conversationId:UUID,userId:UUID){client().postgrest.rpc("add_group_member",buildJsonObject{put("p_conversation_id",conversationId.toString());put("p_user_id",userId.toString())})}
 override suspend fun removeGroupMember(conversationId:UUID,userId:UUID){client().postgrest.rpc("remove_group_member",buildJsonObject{put("p_conversation_id",conversationId.toString());put("p_user_id",userId.toString())})}
 override suspend fun setGroupMemberAdmin(conversationId:UUID,userId:UUID,isAdmin:Boolean){client().postgrest.rpc("set_group_member_admin",buildJsonObject{put("p_conversation_id",conversationId.toString());put("p_user_id",userId.toString());put("p_is_admin",isAdmin)})}
 override suspend fun updateGroupMetadata(conversationId:UUID,title:String,description:String?,avatarUrl:String?){client().postgrest.rpc("update_group_metadata",buildJsonObject{put("p_conversation_id",conversationId.toString());put("p_title",title);put("p_description",description);put("p_avatar_url",avatarUrl)})}
 override suspend fun leaveGroup(conversationId:UUID){client().postgrest.rpc("leave_group",buildJsonObject{put("p_conversation_id",conversationId.toString())})}
 override suspend fun transferGroupOwnership(conversationId:UUID,newOwnerId:UUID){client().postgrest.rpc("transfer_group_ownership",buildJsonObject{put("p_conversation_id",conversationId.toString());put("p_new_owner_id",newOwnerId.toString())})}
 override suspend fun markAsRead(conversationId:UUID){client().postgrest.rpc("mark_conversation_read_v2",buildJsonObject{put("p_conversation_id",conversationId.toString())})}
}
