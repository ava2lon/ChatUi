package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import java.util.UUID

@Dao
interface MessageOutboxDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: MessageOutboxEntity)

    @Query("""
        SELECT * FROM message_outbox
        WHERE account_id = :accountId AND status IN ('Pending', 'Retry')
        ORDER BY created_at ASC LIMIT :limit
    """)
    suspend fun pendingForAccount(accountId: UUID, limit: Int = 100): List<MessageOutboxEntity>

    @Query("""
        UPDATE message_outbox
        SET status = :status, attempt_count = attempt_count + 1, updated_at = :updatedAt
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

    @Query("SELECT COUNT(*) FROM message_outbox WHERE account_id = :accountId AND status IN ('Pending', 'Retry')")
    suspend fun pendingCount(accountId: UUID): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun quarantineLegacy(row: LegacyMessageOutboxQuarantineEntity): Long
}
