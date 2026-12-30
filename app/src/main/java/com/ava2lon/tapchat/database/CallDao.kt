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

    @Query("SELECT * FROM calls WHERE id = :callId LIMIT 1")
    suspend fun getById(callId: UUID): CallEntity?

    @Query("SELECT * FROM calls WHERE id = :callId LIMIT 1")
    fun observeById(callId: UUID): Flow<CallEntity?>

    @Query("SELECT * FROM calls ORDER BY created_at DESC LIMIT :limit")
    fun observeHistory(limit: Int = 100): Flow<List<CallEntity>>

    @Query("DELETE FROM calls WHERE id = :callId")
    suspend fun deleteById(callId: UUID)
}
