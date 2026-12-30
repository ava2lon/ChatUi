package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface CallEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(event: CallEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfAbsent(events: List<CallEventEntity>)

    @Query("SELECT * FROM call_events WHERE call_id = :callId ORDER BY created_at")
    fun observeForCall(callId: UUID): Flow<List<CallEventEntity>>
}
