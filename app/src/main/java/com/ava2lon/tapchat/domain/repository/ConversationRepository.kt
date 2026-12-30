package com.ava2lon.tapchat.domain.repository
import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.model.GroupMember
import kotlinx.coroutines.flow.Flow
interface ConversationRepository {
 fun getConversations():Flow<List<ConversationSummary>>
 fun getConversation(conversationId:String):Flow<ConversationSummary?>
 suspend fun startDirectConversation(otherUserId:String):String
 suspend fun createGroupConversation(title:String,description:String?,memberIds:List<String>):String
 suspend fun getGroupMembers(conversationId:String):List<GroupMember>
 suspend fun addGroupMember(conversationId:String,userId:String)
 suspend fun removeGroupMember(conversationId:String,userId:String)
 suspend fun setGroupMemberAdmin(conversationId:String,userId:String,isAdmin:Boolean)
 suspend fun updateGroupMetadata(conversationId:String,title:String,description:String?,avatarUrl:String?)
 suspend fun leaveGroup(conversationId:String)
 suspend fun transferGroupOwnership(conversationId:String,newOwnerId:String)
 suspend fun markAsRead(conversationId:String)
}
