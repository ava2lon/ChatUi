package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.Call
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface CallHistoryRepository {
    fun observeHistory(limit: Int = 100): Flow<List<Call>>
    suspend fun syncHistory()
    suspend fun getCall(callId: UUID): Call?
}
