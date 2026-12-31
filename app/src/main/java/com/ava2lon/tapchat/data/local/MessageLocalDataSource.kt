package com.ava2lon.tapchat.data.local
import com.ava2lon.tapchat.database.Message
import com.ava2lon.tapchat.database.MessageDao
import com.ava2lon.tapchat.database.MessageOutboxDao
import com.ava2lon.tapchat.database.MessageOutboxEntity
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.model.MessageDirection
import com.ava2lon.tapchat.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
class MessageLocalDataSource(private val dao:MessageDao, private val outboxDao: MessageOutboxDao){
 fun getMessages(id:UUID,accountId:UUID):Flow<List<MessageModel>> = dao.getForConversation(id,accountId).map{rows->rows.map(::toDomain)}
 suspend fun insert(row:Message)=dao.insert(row)
 suspend fun enqueue(row: Message, outbox: MessageOutboxEntity)=outboxDao.enqueue(row,outbox)
 suspend fun pendingForAccount(accountId: UUID)=outboxDao.pendingMessagesForAccount(accountId)
 suspend fun recoverStaleOutbox(accountId: UUID, staleBefore: Long, now: Long)=outboxDao.recoverStaleSending(accountId,staleBefore,now)
 suspend fun pendingOutboxForAccount(accountId: UUID)=outboxDao.pendingForAccount(accountId)
 suspend fun updateOutbox(outboxId: UUID, accountId: UUID, status: String, now: Long)=outboxDao.updateForAccount(outboxId,accountId,status,now)
 suspend fun updateOutboxMessageStatus(outboxId: UUID, accountId: UUID, status: String)=outboxDao.updateMessageStatusForAccount(outboxId,accountId,status)
 suspend fun deleteOutbox(outboxId: UUID, accountId: UUID)=outboxDao.deleteForAccount(outboxId,accountId)
 suspend fun pendingOutboxCount(accountId: UUID)=outboxDao.pendingCount(accountId)
 suspend fun insertAll(rows:List<Message>)=dao.insertAll(rows)
 suspend fun getOlderMessages(id:UUID,cursorAt:Long,cursorId:UUID,limit:Int)=dao.getOlderThan(id,cursorAt,cursorId,limit).map(::toDomain)
 suspend fun updateStatus(id:UUID,status:String)=dao.updateStatus(id,status)
 suspend fun deleteById(id:UUID)=dao.deleteById(id)
 suspend fun deleteByIds(ids:List<UUID>) { ids.distinct().chunked(500).forEach { dao.deleteByIds(it) } }
 suspend fun getConversationId(id:UUID)=dao.getConversationId(id)
 suspend fun failPendingMessages()=dao.failPendingMessages()
 suspend fun pendingMessages()=dao.getPendingMessages()
 suspend fun reconcile(sender:UUID,client:UUID,row:Message)=dao.reconcile(sender,client,row)
 private fun toDomain(m:Message)=MessageModel(m.id,m.conversation_id,m.sender_id,if(m.direction=="Sent")MessageDirection.Sent else MessageDirection.Received,
  when(m.status){"Pending"->MessageStatus.Pending;"Sending"->MessageStatus.Sending;"Sent"->MessageStatus.Sent;"Delivered"->MessageStatus.Delivered;"Read"->MessageStatus.Read;else->MessageStatus.Failed},
  m.body,m.created_at,m.attachment_id,m.clientMessageId,m.replyToId,m.forwardedFromMessageId,m.editedAt,m.deletedAt,m.message_type)
}
