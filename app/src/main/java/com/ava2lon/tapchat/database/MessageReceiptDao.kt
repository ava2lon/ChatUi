package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface MessageReceiptDao {
    @Query("SELECT * FROM message_receipts WHERE message_id = :messageId")
    fun observeForMessage(messageId: UUID): Flow<List<MessageReceiptEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(receipts: List<MessageReceiptEntity>)
}
