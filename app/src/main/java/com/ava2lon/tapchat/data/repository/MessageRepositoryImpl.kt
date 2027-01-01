package com.ava2lon.tapchat.data.repository
import com.ava2lon.tapchat.data.local.MessageLocalDataSource
import com.ava2lon.tapchat.data.local.ConversationLocalDataSource
import com.ava2lon.tapchat.data.remote.ConversationRemoteDataSource
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.data.remote.MessageRemoteDataSource
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.database.Message
import com.ava2lon.tapchat.database.MessageOutboxEntity
import com.ava2lon.tapchat.security.session.SessionSecurityCoordinator
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.model.MessageReactionSummary
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import com.ava2lon.tapchat.data.sync.MessageSyncScheduler
import io.github.jan.supabase.auth.auth
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
class MessageRepositoryImpl(private val local:MessageLocalDataSource,private val remote:MessageRemoteDataSource,private val provider:SupabaseClientProvider,private val syncScheduler:MessageSyncScheduler,private val mediaRepository:MediaRepository, private val sessionSecurity:SessionSecurityCoordinator, private val authRepository:AuthRepository, private val conversationLocal:ConversationLocalDataSource, private val conversationRemote:ConversationRemoteDataSource):MessageRepository{
 override suspend fun retryPendingMessages(accountId:UUID,generation:Long,attempt:Int):Boolean {
  fun sessionIsCurrent():Boolean {
   val liveUser=provider.client?.auth?.currentSessionOrNull()?.user?.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }
   return liveUser==accountId && sessionSecurity.isAuthenticatedSessionCurrent(accountId,generation)
  }
  if(!sessionIsCurrent()) return false
  val now=System.currentTimeMillis()
  local.recoverStaleOutbox(accountId,now-120_000L,now)
  val pending=local.pendingForAccount(accountId)
  val outbox=local.pendingOutboxForAccount(accountId).associateBy { it.message_id }
  for(message in pending){
   val entry=outbox[message.id] ?: continue
   if(!sessionIsCurrent()) return true
   if(entry.attempt_count>=12){
    if(sessionIsCurrent()){
     local.updateOutboxMessageStatus(entry.outboxId,accountId,"Failed")
     local.deleteOutbox(entry.outboxId,accountId)
    }
    continue
   }
   try{
    if(!sessionIsCurrent()) return true
    local.updateOutbox(entry.outboxId,accountId,"Sending",System.currentTimeMillis())
    local.updateOutboxMessageStatus(entry.outboxId,accountId,"Sending")
    if(!sessionIsCurrent()) return true
    val ack=remote.sendMessage(message.conversation_id,message.clientMessageId?:message.id,message.body,message.replyToId,message.forwardedFromMessageId)
    if(!sessionIsCurrent()) return true
    val row=Message(ack.id,ack.conversationId,ack.senderId,"Sent","Sent",ack.body,created_at=ack.createdAt,clientMessageId=ack.clientMessageId,replyToId=ack.replyToMessageId,forwardedFromMessageId=ack.forwardedFromMessageId,editedAt=ack.editedAt,deletedAt=ack.deletedAt)
    local.reconcile(accountId,message.clientMessageId?:message.id,row)
    local.deleteOutbox(entry.outboxId,accountId)
   }catch(e:CancellationException){throw e}
   catch(e:Exception){
    if(!sessionIsCurrent()) return true
    val msg=e.message.orEmpty()
    val permanent=listOf("401","403","42501","22023","P0001","Authentication required","Invalid message","Conversation not found","Reply target unavailable").any{msg.contains(it,true)}
    if(permanent){
     local.updateOutboxMessageStatus(entry.outboxId,accountId,"Failed")
     local.deleteOutbox(entry.outboxId,accountId)
    }else{
     local.updateOutbox(entry.outboxId,accountId,"Retry",System.currentTimeMillis())
     local.updateOutboxMessageStatus(entry.outboxId,accountId,"Pending")
    }
   }
  }
  return sessionIsCurrent() && local.pendingOutboxCount(accountId)>0
 }
 override fun getMessages(conversationId:String):Flow<List<MessageModel>> {
  val id=runCatching{UUID.fromString(conversationId)}.getOrNull()?:return flowOf(emptyList())
  return authRepository.observeSession().flatMapLatest { session ->
   val accountId=(session as? AuthSessionState.SignedIn)?.userId?.let { runCatching{UUID.fromString(it)}.getOrNull() }
   if(accountId==null) flowOf(emptyList()) else flow {
    try {
     val memberships=conversationRemote.listMyConversations()
     conversationLocal.syncActiveMembership(accountId,memberships)
     if(memberships.any { UUID.fromString(it.id)==id }) emitAll(local.getMessages(id,accountId))
     else emit(emptyList())
    } catch(cancelled:CancellationException) { throw cancelled }
    catch(_:Exception) { emit(emptyList()) }
   }
  }
 }
 override suspend fun loadOlderMessages(conversationId:String,cursorAt:Long,cursorId:UUID,limit:Int):List<MessageModel>{
  require(limit in 1..100)
  val conversation=UUID.fromString(conversationId)
  val client=provider.client?:return emptyList()
  val sender=client.auth.currentSessionOrNull()?.user?.id?.let(UUID::fromString)?:return emptyList()
  val memberships=conversationRemote.listMyConversations()
  conversationLocal.syncActiveMembership(sender,memberships)
  if(memberships.none { UUID.fromString(it.id)==conversation }) return emptyList()
  val rows=remote.fetchOlderMessages(conversation,cursorAt,cursorId,limit)
  local.insertAll(rows.map{m->Message(m.id,m.conversationId,m.senderId,if(m.senderId==sender)"Sent" else "Received","Sent",m.body,created_at=m.createdAt,clientMessageId=m.clientMessageId,replyToId=m.replyToMessageId,forwardedFromMessageId=m.forwardedFromMessageId,editedAt=m.editedAt,deletedAt=m.deletedAt,message_type=m.messageType)})
  mediaRepository.syncAttachments(rows.map { it.id })
  local.deleteByIds(remote.fetchMyDeletedMessageIds(conversation))
  return local.getOlderMessages(conversation,sender,cursorAt,cursorId,limit)
 }
 override suspend fun syncLatestMessages(conversationId:String){
  val id=UUID.fromString(conversationId)
  val client=provider.client?:return
  val sender=client.auth.currentSessionOrNull()?.user?.id?.let(UUID::fromString)?:return
  val memberships=conversationRemote.listMyConversations()
  conversationLocal.syncActiveMembership(sender,memberships)
  if(memberships.none { UUID.fromString(it.id)==id }) return
  val generation=sessionSecurity.snapshot.value.generation
  if(sessionSecurity.isAuthenticatedSessionCurrent(sender,generation)) syncScheduler.enqueue(sender,generation)
  val rows=remote.fetchLatestMessages(id,50)
  local.insertAll(rows.map{m->Message(m.id,m.conversationId,m.senderId,if(m.senderId==sender)"Sent" else "Received","Sent",m.body,created_at=m.createdAt,clientMessageId=m.clientMessageId,replyToId=m.replyToMessageId,forwardedFromMessageId=m.forwardedFromMessageId,editedAt=m.editedAt,deletedAt=m.deletedAt,message_type=m.messageType)})
  mediaRepository.syncAttachments(rows.map { it.id })
  local.deleteByIds(remote.fetchMyDeletedMessageIds(id))
  remote.acknowledgeDelivered(rows.filter{it.senderId!=sender}.map{it.id})
  remote.fetchReceiptStatuses(rows.filter{it.senderId==sender}.map{it.id}).forEach{status->
   val value=when{
    status.recipientCount>0&&status.readCount>=status.recipientCount->"Read"
    status.recipientCount>0&&status.deliveredCount>=status.recipientCount->"Delivered"
    else->"Sent"
   }
   local.updateStatus(status.messageId,value)
  }
 }
 override suspend fun editMessage(messageId:UUID,body:String) {
  require(body.isNotBlank() && body.length<=10000) { "Message must contain 1 to 10000 characters." }
  remote.editMessage(messageId,body)
  val conversationId = localConversationId(messageId)
  if (conversationId != null) syncLatestMessages(conversationId.toString())
 }
 override suspend fun deleteMessageForEveryone(messageId:UUID) {
  val conversationId = local.getConversationId(messageId)
  remote.deleteMessageForEveryone(messageId)
  local.deleteById(messageId)
  if (conversationId != null) syncLatestMessages(conversationId.toString())
 }
 override suspend fun deleteMessageForMe(messageId:UUID) {
  remote.deleteMessageForMe(messageId)
  local.deleteById(messageId)
 }
 override suspend fun getReactions(messageIds:List<UUID>):Map<UUID,MessageReactionSummary> {
  if(messageIds.isEmpty()) return emptyMap()
  val currentUserId = provider.client?.auth?.currentSessionOrNull()?.user?.id?.let(UUID::fromString)
  return remote.fetchReactions(messageIds.distinct().take(100)).groupBy { it.messageId }.mapValues { (_,rows) ->
   MessageReactionSummary(
    counts = rows.groupingBy { it.reaction }.eachCount(),
    mine = if (currentUserId == null) emptySet() else rows.filter { it.userId == currentUserId }.map { it.reaction }.toSet()
   )
  }
 }
 override suspend fun setReaction(messageId:UUID,reaction:String) = remote.setReaction(messageId,reaction)
 override suspend fun removeReaction(messageId:UUID,reaction:String) = remote.removeReaction(messageId,reaction)
 private suspend fun localConversationId(messageId:UUID):UUID? = local.getConversationId(messageId)
 override suspend fun createPendingMediaMessage(conversationId:String,body:String,messageType:String,messageId:UUID,replyToMessageId:UUID?,forwardedFromMessageId:UUID?):UUID {
  require(messageType in setOf("image","video","audio","voice","document"))
  require(body.length<=10000)
  val conversation=UUID.fromString(conversationId)
  val client=provider.client?:error("Supabase backend is unavailable.")
  val sender=client.auth.currentSessionOrNull()?.user?.id?.let(UUID::fromString)?:error("Authentication is required.")
  local.insert(Message(messageId,conversation,sender,"Sent","Pending",body,created_at=System.currentTimeMillis(),clientMessageId=messageId,replyToId=replyToMessageId,forwardedFromMessageId=forwardedFromMessageId,message_type=messageType))
  return messageId
 }
 override suspend fun updateMediaMessageStatus(messageId:UUID,status:String) {
  require(status in setOf("Pending","Sending","Sent","Failed"))
  local.updateStatus(messageId,status)
 }
 override suspend fun sendMessage(conversationId:String,body:String){sendMessage(conversationId,body,UUID.randomUUID())}
 override suspend fun sendMessage(conversationId:String,body:String,clientMessageId:UUID,replyToMessageId:UUID?,forwardedFromMessageId:UUID?):UUID{
  val conversation=UUID.fromString(conversationId);require(body.isNotBlank()&&body.length<=10000){"Message must contain 1 to 10000 characters."}
  val client=provider.client?:error("Supabase backend is unavailable.")
  val sender=client.auth.currentSessionOrNull()?.user?.id?.let(UUID::fromString)?:error("Authentication is required.")
  val generation=sessionSecurity.snapshot.value.generation
  check(sessionSecurity.isAuthenticatedSessionCurrent(sender,generation)) { "Authenticated session is not ready for message delivery." }
  val now=System.currentTimeMillis()
  val message=Message(clientMessageId,conversation,sender,"Sent","Pending",body,created_at=now,clientMessageId=clientMessageId,replyToId=replyToMessageId,forwardedFromMessageId=forwardedFromMessageId)
  val outbox=MessageOutboxEntity(UUID.randomUUID(),clientMessageId,sender,"Pending",0,now,now)
  local.enqueue(message,outbox)
  syncScheduler.enqueue(sender,generation)
  try{
   check(sessionSecurity.isAuthenticatedSessionCurrent(sender,generation) && client.auth.currentSessionOrNull()?.user?.id==sender.toString()) { "Account session changed before message delivery." }
   local.updateOutbox(outbox.outboxId,sender,"Sending",System.currentTimeMillis())
   local.updateOutboxMessageStatus(outbox.outboxId,sender,"Sending")
   val ack=remote.sendMessage(conversation,clientMessageId,body,replyToMessageId,forwardedFromMessageId)
   check(sessionSecurity.isAuthenticatedSessionCurrent(sender,generation) && client.auth.currentSessionOrNull()?.user?.id==sender.toString()) { "Account session changed during message delivery." }
   val row=Message(ack.id,ack.conversationId,ack.senderId,"Sent","Sent",ack.body,created_at=ack.createdAt,clientMessageId=ack.clientMessageId,replyToId=ack.replyToMessageId,forwardedFromMessageId=ack.forwardedFromMessageId,editedAt=ack.editedAt,deletedAt=ack.deletedAt)
   local.reconcile(sender,clientMessageId,row)
   local.deleteOutbox(outbox.outboxId,sender)
   return ack.id
  }catch(e:CancellationException){
   if(sessionSecurity.isAuthenticatedSessionCurrent(sender,generation)){
    local.updateOutbox(outbox.outboxId,sender,"Pending",System.currentTimeMillis())
    local.updateOutboxMessageStatus(outbox.outboxId,sender,"Pending")
   }
   throw e
  }catch(e:Exception){
   if(!sessionSecurity.isAuthenticatedSessionCurrent(sender,generation)) throw e
   val msg=e.message.orEmpty()
   val permanent=listOf("401","403","42501","22023","P0001","Authentication required","Invalid message","Conversation not found","Reply target unavailable").any{msg.contains(it,true)}
   if(permanent){
    local.updateOutboxMessageStatus(outbox.outboxId,sender,"Failed")
    local.deleteOutbox(outbox.outboxId,sender)
   }else{
    local.updateOutbox(outbox.outboxId,sender,"Retry",System.currentTimeMillis())
    local.updateOutboxMessageStatus(outbox.outboxId,sender,"Pending")
    syncScheduler.enqueue(sender,generation)
   }
   throw e
  }
 }
}
