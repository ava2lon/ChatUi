package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.CallType
import java.util.UUID

interface CallTelecomRepository {
    suspend fun registerCall(
        callId: UUID,
        displayName: String,
        type: CallType,
        incoming: Boolean,
        onAnswer: suspend (CallType) -> Unit,
        onDisconnect: suspend () -> Unit,
        onSetActive: suspend () -> Unit,
        onSetInactive: suspend () -> Unit
    )
    suspend fun setActive(callId: UUID)
    suspend fun setInactive(callId: UUID)
    suspend fun disconnect(callId: UUID)
}
