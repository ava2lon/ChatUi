package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import java.util.UUID

@Dao
interface MessageOutboxDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: MessageOutboxEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMessage(message: Message)

    @Transaction
    suspend fun enqueue(message: Message, row: MessageOutboxEntity) {
        require(message.id == row.message_id) { "Outbox row must reference the enqueued message." }
        require(message.sender_id == row.account_id) { "Outbox owner must match the message sender." }
        insertMessage(message)
        insert(row)
    }

    @Query("SELECT m.* FROM messages m INNER JOIN message_outbox o ON o.message_id = m.id WHERE o.account_id = :accountId AND o.status IN ('Pending', 'Retry') ORDER BY o.created_at ASC LIMIT :limit")
    suspend fun pendingMessagesForAccount(accountId: UUID, limit: Int = 100): List<Message>

    @Query("UPDATE messages SET status = :messageStatus WHERE id = (SELECT message_id FROM message_outbox WHERE outboxId = :outboxId AND account_id = :accountId)")
    suspend fun updateMessageStatusForAccount(outboxId: UUID, accountId: UUID, messageStatus: String): Int

    @Query("""
        SELECT * FROM message_outbox
        WHERE account_id = :accountId AND status IN ('Pending', 'Retry')
        ORDER BY created_at ASC LIMIT :limit
    """)
    suspend fun pendingForAccount(accountId: UUID, limit: Int = 100): List<MessageOutboxEntity>

    @Query("""
        UPDATE message_outbox
        SET status = :status, attempt_count = attempt_count + CASE WHEN :status = 'Sending' THEN 1 ELSE 0 END, updated_at = :updatedAt
        WHERE outboxId = :outboxId AND account_id = :accountId
    """)
    suspend fun updateForAccount(
        outboxId: UUID,
        accountId: UUID,
        status: String,
        updatedAt: Long
    ): Int

    @Query("DELETE FROM message_outbox WHERE outboxId = :outboxId AND account_id = :accountId")
    suspend fun deleteForAccount(outboxId: UUID, accountId: UUID): Int

    @Query("UPDATE message_outbox SET status = 'Retry', updated_at = :now WHERE account_id = :accountId AND status = 'Sending' AND updated_at < :staleBefore")
    suspend fun recoverStaleSending(accountId: UUID, staleBefore: Long, now: Long): Int

    @Query("SELECT COUNT(*) FROM message_outbox WHERE account_id = :accountId AND status IN ('Pending', 'Retry', 'Sending')")
    suspend fun pendingCount(accountId: UUID): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun quarantineLegacy(row: LegacyMessageOutboxQuarantineEntity): Long
}
