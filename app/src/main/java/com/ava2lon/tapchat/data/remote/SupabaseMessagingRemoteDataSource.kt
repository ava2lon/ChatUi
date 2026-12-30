package com.ava2lon.tapchat.data.remote
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
@Serializable
private data class MessageReactionDto(@SerialName("message_id") val messageId:String,@SerialName("user_id") val userId:String,val reaction:String)
@Serializable
private data class ReceiptStatusDto(@SerialName("message_id") val messageId:String,@SerialName("delivered_count") val deliveredCount:Int,@SerialName("read_count") val readCount:Int,@SerialName("recipient_count") val recipientCount:Int)
@Serializable
private data class MessageRpcDto(
 val id:String,
 @SerialName("conversation_id") val conversationId:String,
 @SerialName("sender_id") val senderId:String,
 @SerialName("client_message_id") val clientMessageId:String,
 val body:String,
 @SerialName("created_at") val createdAt:String,
 @SerialName("reply_to_id") val replyToId:String?=null,
 @SerialName("forwarded_from_message_id") val forwardedFromMessageId:String?=null,
 @SerialName("edited_at") val editedAt:String?=null,
 @SerialName("deleted_at") val deletedAt:String?=null,
 @SerialName("message_type") val messageType:String="text"
)
@Singleton
class SupabaseMessagingRemoteDataSource @Inject constructor(private val provider:SupabaseClientProvider):MessageRemoteDataSource {
 override suspend fun sendMessage(conversationId:UUID,clientMessageId:UUID,body:String,replyToMessageId:UUID?,forwardedFromMessageId:UUID?):RemoteMessage {
  val client=provider.client?:throw BackendUnavailableException()
  val rows=client.postgrest.rpc("send_message_v2",buildJsonObject {
   put("p_conversation_id",conversationId.toString())
   put("p_client_message_id",clientMessageId.toString())
   put("p_body",body)
   put("p_reply_to_message_id",replyToMessageId?.toString())
   put("p_forwarded_from_message_id",forwardedFromMessageId?.toString())
  }).decodeList<MessageRpcDto>()
  return rows.singleOrNull()?.toRemote() ?: error("Message RPC did not return exactly one persisted row.")
 }
 override suspend fun fetchReceiptStatuses(messageIds:List<UUID>):List<RemoteReceiptStatus>{
  if(messageIds.isEmpty())return emptyList()
  require(messageIds.size<=100)
  val client=provider.client?:throw BackendUnavailableException()
  return client.postgrest.rpc("get_message_receipt_status",buildJsonObject{
   put("p_message_ids",kotlinx.serialization.json.buildJsonArray{messageIds.forEach{add(it.toString())}})
  }).decodeList<ReceiptStatusDto>().map{RemoteReceiptStatus(UUID.fromString(it.messageId),it.deliveredCount,it.readCount,it.recipientCount)}
 }
 override suspend fun acknowledgeDelivered(messageIds:List<UUID>) {
  if(messageIds.isEmpty()) return
  require(messageIds.size<=100) { "Receipt batch cannot exceed 100 messages." }
  val client=provider.client?:throw BackendUnavailableException()
  client.postgrest.rpc("acknowledge_messages_delivered",buildJsonObject {
   put("p_message_ids",kotlinx.serialization.json.buildJsonArray{messageIds.forEach{add(it.toString())}})
  })
 }
 override suspend fun editMessage(messageId:UUID,body:String) {
  require(body.isNotBlank() && body.length<=10000) { "Message must contain 1 to 10000 characters." }
  val client=provider.client?:throw BackendUnavailableException()
  client.postgrest.rpc("edit_message",buildJsonObject {
   put("p_message_id",messageId.toString())
   put("p_body",body)
  })
 }
 override suspend fun deleteMessageForEveryone(messageId:UUID) {
  val client=provider.client?:throw BackendUnavailableException()
  client.postgrest.rpc("delete_message_for_everyone",buildJsonObject { put("p_message_id",messageId.toString()) })
 }
 override suspend fun deleteMessageForMe(messageId:UUID) {
  val client=provider.client?:throw BackendUnavailableException()
  client.postgrest.rpc("delete_message_for_me",buildJsonObject { put("p_message_id",messageId.toString()) })
 }
 override suspend fun fetchReactions(messageIds:List<UUID>):List<RemoteMessageReaction> {
  if(messageIds.isEmpty()) return emptyList()
  require(messageIds.size<=100)
  val client=provider.client?:throw BackendUnavailableException()
  return client.postgrest.from("message_reactions").select(Columns.list("message_id","user_id","reaction")) {
   filter { isIn("message_id",messageIds.map(UUID::toString)) }
  }.decodeList<MessageReactionDto>().map { RemoteMessageReaction(UUID.fromString(it.messageId),UUID.fromString(it.userId),it.reaction) }
 }
 override suspend fun setReaction(messageId:UUID,reaction:String) {
  require(reaction.isNotBlank() && reaction.length<=16) { "Reaction must contain 1 to 16 characters." }
  val client=provider.client?:throw BackendUnavailableException()
  client.postgrest.rpc("set_message_reaction",buildJsonObject {
   put("p_message_id",messageId.toString())
   put("p_reaction",reaction)
  })
 }
 override suspend fun removeReaction(messageId:UUID,reaction:String) {
  val client=provider.client?:throw BackendUnavailableException()
  client.postgrest.rpc("remove_message_reaction",buildJsonObject {
   put("p_message_id",messageId.toString())
   put("p_reaction",reaction)
  })
 }
 override suspend fun fetchMyDeletedMessageIds(conversationId:UUID):List<UUID>{
  val client=provider.client?:throw BackendUnavailableException()
  return client.postgrest.rpc("list_my_deleted_message_ids",buildJsonObject {
   put("p_conversation_id",conversationId.toString())
  }).decodeList<String>().map(UUID::fromString)
 }
 override suspend fun fetchOlderMessages(conversationId:UUID,beforeAt:Long,beforeId:UUID,limit:Int):List<RemoteMessage>{
  require(limit in 1..100)
  val client=provider.client?:throw BackendUnavailableException()
  return client.postgrest.rpc("list_messages",buildJsonObject{
   put("p_conversation_id",conversationId.toString())
   put("p_before",Instant.ofEpochMilli(beforeAt).toString())
   put("p_before_id",beforeId.toString())
   put("p_limit",limit)
  }).decodeList<MessageRpcDto>().map{it.toRemote()}
 }
 override suspend fun fetchLatestMessages(conversationId:UUID,limit:Int):List<RemoteMessage> {
  require(limit in 1..100) { "Message page size must be between 1 and 100." }
  val client=provider.client?:throw BackendUnavailableException()
  return client.postgrest.rpc("list_messages",buildJsonObject {
   put("p_conversation_id",conversationId.toString())
   put("p_before",JsonNull)
   put("p_before_id",JsonNull)
   put("p_limit",limit)
  }).decodeList<MessageRpcDto>().map { it.toRemote() }
 }
 private fun MessageRpcDto.toRemote()=RemoteMessage(
  UUID.fromString(id),UUID.fromString(conversationId),UUID.fromString(senderId),
  UUID.fromString(clientMessageId),body,Instant.parse(createdAt).toEpochMilli(),
  replyToId?.let(UUID::fromString),forwardedFromMessageId?.let(UUID::fromString),
  editedAt?.let{Instant.parse(it).toEpochMilli()},deletedAt?.let{Instant.parse(it).toEpochMilli()},messageType
 )
}
