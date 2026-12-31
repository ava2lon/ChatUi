package com.ava2lon.tapchat.domain.repository
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.model.MessageReactionSummary
import kotlinx.coroutines.flow.Flow
import java.util.UUID
interface MessageRepository{
 fun getMessages(conversationId:String):Flow<List<MessageModel>>
 suspend fun retryPendingMessages(accountId:UUID, generation:Long, attempt:Int):Boolean
 suspend fun syncLatestMessages(conversationId:String)
 suspend fun loadOlderMessages(conversationId:String,cursorAt:Long,cursorId:UUID,limit:Int=50):List<MessageModel>
 suspend fun sendMessage(conversationId:String,body:String)
 suspend fun sendMessage(conversationId:String,body:String,clientMessageId:UUID,replyToMessageId:UUID?=null,forwardedFromMessageId:UUID?=null):UUID
 suspend fun createPendingMediaMessage(conversationId:String,body:String,messageType:String,messageId:UUID,replyToMessageId:UUID?=null,forwardedFromMessageId:UUID?=null):UUID
 suspend fun updateMediaMessageStatus(messageId:UUID,status:String)
 suspend fun editMessage(messageId:UUID,body:String)
 suspend fun deleteMessageForEveryone(messageId:UUID)
 suspend fun deleteMessageForMe(messageId:UUID)
 suspend fun getReactions(messageIds:List<UUID>):Map<UUID,MessageReactionSummary>
 suspend fun setReaction(messageId:UUID,reaction:String)
 suspend fun removeReaction(messageId:UUID,reaction:String)
}
