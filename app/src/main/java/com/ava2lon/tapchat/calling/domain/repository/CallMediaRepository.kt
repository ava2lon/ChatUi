package com.ava2lon.tapchat.calling.domain.repository

import com.ava2lon.tapchat.calling.domain.model.CallType

interface CallMediaRepository {
    suspend fun hasMicrophonePermission(): Boolean
    suspend fun hasCameraPermission(): Boolean
    suspend fun requestMediaAccess(type: CallType): Boolean
    suspend fun setMicrophoneEnabled(enabled: Boolean)
    suspend fun setCameraEnabled(enabled: Boolean)
    suspend fun switchCamera()
    suspend fun releaseCapture()
}
