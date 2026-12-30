package com.ava2lon.tapchat.data.repository
import com.ava2lon.tapchat.data.local.MessageLocalDataSource
import com.ava2lon.tapchat.data.remote.MessageRemoteDataSource
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.database.Message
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
class MessageRepositoryImpl(private val local:MessageLocalDataSource,private val remote:MessageRemoteDataSource,private val provider:SupabaseClientProvider,private val syncScheduler:MessageSyncScheduler,private val mediaRepository:MediaRepository):MessageRepository{
 override suspend fun retryPendingMessages(attempt:Int):Boolean {
  if(attempt>=12){local.failPendingMessages();return false}
  val client=provider.client?:return false
  if(client.auth.currentSessionOrNull()?.user?.id.isNullOrBlank())return false
  val pending=local.pendingMessages()
  for(message in pending){
   try{sendMessage(message.conversation_id.toString(),message.body,message.clientMessageId?:message.id,message.replyToId,message.forwardedFromMessageId)}
   catch(e:CancellationException){throw e}
   catch(_:Exception){ }
  }
  return local.pendingMessages().isNotEmpty()
 }
 override fun getMessages(conversationId:String):Flow<List<MessageModel>> = runCatching{UUID.fromString(conversationId)}.fold(local::getMessages){flowOf(emptyList())}
 override suspend fun loadOlderMessages(conversationId:String,cursorAt:Long,cursorId:UUID,limit:Int):List<MessageModel>{
  require(limit in 1..100)
  val conversation=UUID.fromString(conversationId)
  val client=provider.client?:return local.getOlderMessages(conversation,cursorAt,cursorId,limit)
  val sender=client.auth.currentSessionOrNull()?.user?.id?.let(UUID::fromString)
   ?:return local.getOlderMessages(conversation,cursorAt,cursorId,limit)
  val rows=remote.fetchOlderMessages(conversation,cursorAt,cursorId,limit)
  local.insertAll(rows.map{m->Message(m.id,m.conversationId,m.senderId,if(m.senderId==sender)"Sent" else "Received","Sent",m.body,created_at=m.createdAt,clientMessageId=m.clientMessageId,replyToId=m.replyToMessageId,forwardedFromMessageId=m.forwardedFromMessageId,editedAt=m.editedAt,deletedAt=m.deletedAt,message_type=m.messageType)})
  mediaRepository.syncAttachments(rows.map { it.id })
  local.deleteByIds(remote.fetchMyDeletedMessageIds(conversation))
  return local.getOlderMessages(conversation,cursorAt,cursorId,limit)
 }
 override suspend fun syncLatestMessages(conversationId:String){
  val id=UUID.fromString(conversationId)
  val client=provider.client?:return
  val sender=client.auth.currentSessionOrNull()?.user?.id?.let(UUID::fromString)?:return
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
  local.insert(Message(clientMessageId,conversation,sender,"Sent","Pending",body,created_at=System.currentTimeMillis(),clientMessageId=clientMessageId,replyToId=replyToMessageId,forwardedFromMessageId=forwardedFromMessageId))
  syncScheduler.enqueue()
  try{
   local.updateStatus(clientMessageId,"Sending")
   val ack=remote.sendMessage(conversation,clientMessageId,body,replyToMessageId,forwardedFromMessageId)
   val row=Message(ack.id,ack.conversationId,ack.senderId,"Sent","Sent",ack.body,created_at=ack.createdAt,clientMessageId=ack.clientMessageId,replyToId=ack.replyToMessageId,forwardedFromMessageId=ack.forwardedFromMessageId,editedAt=ack.editedAt,deletedAt=ack.deletedAt)
   local.reconcile(sender,clientMessageId,row);return ack.id
  }catch(e:CancellationException){local.updateStatus(clientMessageId,"Pending");throw e}
  catch(e:Exception){val msg=e.message.orEmpty();val permanent=listOf("401","403","42501","22023","P0001","Authentication required","Invalid message","Conversation not found","Reply target unavailable").any{msg.contains(it,true)};local.updateStatus(clientMessageId,if(permanent)"Failed" else "Pending");if(!permanent)syncScheduler.enqueue();throw e}
 }
}
