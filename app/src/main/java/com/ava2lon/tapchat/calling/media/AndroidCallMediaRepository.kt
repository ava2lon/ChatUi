package com.ava2lon.tapchat.calling.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.repository.CallMediaRepository
import com.ava2lon.tapchat.calling.domain.repository.WebRtcRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidCallMediaRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val webRtcRepository: WebRtcRepository
) : CallMediaRepository {
    override suspend fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override suspend fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    override suspend fun requestMediaAccess(type: CallType): Boolean =
        hasMicrophonePermission() && (type != CallType.VIDEO || hasCameraPermission())

    override suspend fun setMicrophoneEnabled(callId: UUID, enabled: Boolean) =
        webRtcRepository.setMicrophoneEnabled(callId, enabled)

    override suspend fun setCameraEnabled(callId: UUID, enabled: Boolean) {
        check(hasCameraPermission() || !enabled) { "Camera permission has not been granted." }
        webRtcRepository.setCameraEnabled(callId, enabled)
    }

    override suspend fun switchCamera(callId: UUID) {
        check(hasCameraPermission()) { "Camera permission has not been granted." }
        webRtcRepository.switchCamera(callId)
    }

    override suspend fun releaseCapture(callId: UUID) {
        webRtcRepository.closeSession(callId)
    }
}
