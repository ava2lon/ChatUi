package com.ava2lon.tapchat.data.remote
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
@Serializable private data class MessageRpcDto(val id:String,@SerialName("conversation_id") val conversationId:String,@SerialName("sender_id") val senderId:String,@SerialName("client_message_id") val clientMessageId:String,val body:String,@SerialName("created_at") val createdAt:String,@SerialName("reply_to_id") val replyToId:String?=null,@SerialName("forwarded_from_message_id") val forwardedFromMessageId:String?=null,@SerialName("edited_at") val editedAt:String?=null,@SerialName("deleted_at") val deletedAt:String?=null)
@Singleton class SupabaseMessagingRemoteDataSource @Inject constructor(private val provider:SupabaseClientProvider):MessageRemoteDataSource{
 override suspend fun sendMessage(conversationId:UUID,clientMessageId:UUID,body:String,replyToMessageId:UUID?,forwardedFromMessageId:UUID?):RemoteMessage{
  val client=provider.client?:throw BackendUnavailableException()
  val rows=client.postgrest.rpc("send_message_v2",buildJsonObject{
   put("p_conversation_id",conversationId.toString());put("p_client_message_id",clientMessageId.toString());put("p_body",body)
   put("p_reply_to_message_id",replyToMessageId?.toString());put("p_forwarded_from_message_id",forwardedFromMessageId?.toString())
  }).decodeList<MessageRpcDto>()
  val r=rows.singleOrNull()?:error("Message RPC did not return exactly one persisted row.")
  return RemoteMessage(UUID.fromString(r.id),UUID.fromString(r.conversationId),UUID.fromString(r.senderId),UUID.fromString(r.clientMessageId),r.body,Instant.parse(r.createdAt).toEpochMilli(),r.replyToId?.let(UUID::fromString),r.forwardedFromMessageId?.let(UUID::fromString),r.editedAt?.let{Instant.parse(it).toEpochMilli()},r.deletedAt?.let{Instant.parse(it).toEpochMilli()})
 }
}
