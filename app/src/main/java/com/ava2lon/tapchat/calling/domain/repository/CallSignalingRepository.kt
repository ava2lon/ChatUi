package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.CallInvite
import com.ava2lon.tapchat.calling.domain.model.CallSignal
import com.ava2lon.tapchat.calling.domain.model.CallSignalDraft
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface CallSignalingRepository {
    fun observeCall(callId: UUID): Flow<CallSignal>
    fun observeIncomingInvites(): Flow<CallInvite>
    suspend fun send(signal: CallSignalDraft)
}
