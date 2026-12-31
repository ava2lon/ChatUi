package com.ava2lon.tapchat.data.repository
import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.data.remote.ConversationRemoteDataSource
import com.ava2lon.tapchat.database.Conversation
import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.model.GroupMember
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.security.session.SessionSecurityCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.util.UUID
class ConversationRepositoryImpl(private val local:ConversationLocalDataSource,private val remote:ConversationRemoteDataSource,private val sessionSecurity:SessionSecurityCoordinator):ConversationRepository {
 override fun getConversations():Flow<List<ConversationSummary>> =
  sessionSecurity.snapshot.flatMapLatest { snapshot ->
   snapshot.accountId?.let(local::getConversations) ?: flowOf(emptyList())
  }
 override fun getConversation(conversationId:String):Flow<ConversationSummary?> = try {
  val id=UUID.fromString(conversationId)
  kotlinx.coroutines.flow.flow { emit(local.getConversation(id)?.let{c->ConversationSummary(c.id,c.title?:"Conversation",c.avatarUrl,null,c.updatedAt,0,c.isGroup,c.description)}) }
 }catch(_:IllegalArgumentException){kotlinx.coroutines.flow.flow{emit(null)}}
 override suspend fun startDirectConversation(otherUserId:String):String {
  val id=remote.startDirectConversation(UUID.fromString(otherUserId))
  local.insert(Conversation(id=id,isGroup=false,updatedAt=System.currentTimeMillis(),createdAt=System.currentTimeMillis()))
  return id.toString()
 }
 override suspend fun createGroupConversation(title:String,description:String?,memberIds:List<String>):String {
  val id=remote.createGroupConversation(title,description,memberIds.map(UUID::fromString))
  local.insert(Conversation(id=id,title=title,isGroup=true,updatedAt=System.currentTimeMillis(),createdAt=System.currentTimeMillis(),description=description))
  return id.toString()
 }
 override suspend fun getGroupMembers(conversationId:String):List<GroupMember> =
  remote.listGroupMembers(UUID.fromString(conversationId)).map {
   GroupMember(it.userId,it.username,it.displayName,it.role,it.joinedAt)
  }
 override suspend fun addGroupMember(conversationId:String,userId:String)=remote.addGroupMember(UUID.fromString(conversationId),UUID.fromString(userId))
 override suspend fun removeGroupMember(conversationId:String,userId:String) {
  val conversation=UUID.fromString(conversationId)
  val member=UUID.fromString(userId)
  remote.removeGroupMember(conversation,member)
  local.deactivateParticipant(conversation,member)
 }
 override suspend fun setGroupMemberAdmin(conversationId:String,userId:String,isAdmin:Boolean)=remote.setGroupMemberAdmin(UUID.fromString(conversationId),UUID.fromString(userId),isAdmin)
 override suspend fun updateGroupMetadata(conversationId:String,title:String,description:String?,avatarUrl:String?) {
  val id = UUID.fromString(conversationId)
  remote.updateGroupMetadata(id,title,description,avatarUrl)
  local.updateGroupMetadata(id,title,description,avatarUrl)
 }
 override suspend fun leaveGroup(conversationId:String) {
  val conversation=UUID.fromString(conversationId)
  val account=sessionSecurity.snapshot.value.accountId
  remote.leaveGroup(conversation)
  if(account!=null) local.deactivateParticipant(conversation,account)
 }
 override suspend fun transferGroupOwnership(conversationId:String,newOwnerId:String)=remote.transferGroupOwnership(UUID.fromString(conversationId),UUID.fromString(newOwnerId))
 override suspend fun markAsRead(conversationId:String)=remote.markAsRead(UUID.fromString(conversationId))
}
