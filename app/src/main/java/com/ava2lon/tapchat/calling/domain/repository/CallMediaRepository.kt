package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.CallType
import java.util.UUID

interface CallMediaRepository {
    suspend fun hasMicrophonePermission(): Boolean
    suspend fun hasCameraPermission(): Boolean

    /** Checks permissions already granted by Android. UI must request missing permissions explicitly. */
    suspend fun requestMediaAccess(type: CallType): Boolean

    suspend fun setMicrophoneEnabled(callId: UUID, enabled: Boolean)
    suspend fun setCameraEnabled(callId: UUID, enabled: Boolean)
    suspend fun switchCamera(callId: UUID)
    suspend fun releaseCapture(callId: UUID)
}
