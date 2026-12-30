package com.ava2lon.tapchat.data.remote
import java.util.UUID
interface MessageRemoteDataSource {
 suspend fun sendMessage(conversationId:UUID,clientMessageId:UUID,body:String,replyToMessageId:UUID?,forwardedFromMessageId:UUID?):RemoteMessage
 suspend fun fetchLatestMessages(conversationId:UUID,limit:Int):List<RemoteMessage>
 suspend fun fetchOlderMessages(conversationId:UUID,beforeAt:Long,beforeId:UUID,limit:Int):List<RemoteMessage>
 suspend fun fetchMyDeletedMessageIds(conversationId:UUID):List<UUID>
 suspend fun acknowledgeDelivered(messageIds:List<UUID>)
 suspend fun fetchReceiptStatuses(messageIds:List<UUID>):List<RemoteReceiptStatus>
 suspend fun editMessage(messageId:UUID,body:String)
 suspend fun deleteMessageForEveryone(messageId:UUID)
 suspend fun deleteMessageForMe(messageId:UUID)
 suspend fun fetchReactions(messageIds:List<UUID>):List<RemoteMessageReaction>
 suspend fun setReaction(messageId:UUID,reaction:String)
 suspend fun removeReaction(messageId:UUID,reaction:String)
}
data class RemoteMessage(val id:UUID,val conversationId:UUID,val senderId:UUID,val clientMessageId:UUID,val body:String,val createdAt:Long,val replyToMessageId:UUID?,val forwardedFromMessageId:UUID?,val editedAt:Long?,val deletedAt:Long?,val messageType:String="text")
data class RemoteReceiptStatus(val messageId:UUID,val deliveredCount:Int,val readCount:Int,val recipientCount:Int)
data class RemoteMessageReaction(val messageId:UUID,val userId:UUID,val reaction:String)
