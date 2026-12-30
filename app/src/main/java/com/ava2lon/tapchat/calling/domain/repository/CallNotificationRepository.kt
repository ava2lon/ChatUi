package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.CallInvite
import java.util.UUID

interface CallNotificationRepository {
    suspend fun showIncomingCall(invite: CallInvite)
    suspend fun showMissedCall(callId: UUID)
    suspend fun cancelCallNotification(callId: UUID)
}
