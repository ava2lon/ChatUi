package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface CallParticipantDao {
    @Upsert
    suspend fun upsertAll(participants: List<CallParticipantEntity>)

    @Query("SELECT * FROM call_participants WHERE call_id = :callId ORDER BY created_at")
    fun observeForCall(callId: UUID): Flow<List<CallParticipantEntity>>

    @Query("SELECT * FROM call_participants WHERE call_id = :callId ORDER BY created_at")
    suspend fun getForCall(callId: UUID): List<CallParticipantEntity>

    @Query("DELETE FROM call_participants WHERE call_id = :callId")
    suspend fun deleteForCall(callId: UUID)
}
