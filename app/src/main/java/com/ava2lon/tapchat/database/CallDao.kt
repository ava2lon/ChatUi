package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface CallDao {
    @Upsert
    suspend fun upsert(call: CallEntity)

    @Upsert
    suspend fun upsertAll(calls: List<CallEntity>)

    @Query("SELECT * FROM calls WHERE account_id = :accountId AND id = :callId LIMIT 1")
    suspend fun getById(accountId: UUID, callId: UUID): CallEntity?

    @Query("SELECT * FROM calls WHERE account_id = :accountId AND id = :callId LIMIT 1")
    fun observeById(accountId: UUID, callId: UUID): Flow<CallEntity?>

    @Query("SELECT * FROM calls WHERE account_id = :accountId ORDER BY created_at DESC LIMIT :limit")
    fun observeHistory(accountId: UUID, limit: Int = 100): Flow<List<CallEntity>>

    @Query("DELETE FROM calls WHERE account_id = :accountId AND id = :callId")
    suspend fun deleteById(accountId: UUID, callId: UUID)
}
