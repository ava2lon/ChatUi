package com.ava2lon.tapchat.feature.calls

import com.ava2lon.tapchat.calling.domain.model.Call
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRoute
import java.util.UUID

data class ActiveCallUiState(
    val callId: UUID? = null,
    val call: Call? = null,
    val isCurrentUserCaller: Boolean = false,
    val isLoading: Boolean = true,
    val microphoneEnabled: Boolean = true,
    val cameraEnabled: Boolean = true,
    val remoteVideoTrackIds: List<String> = emptyList(),
    val routes: List<CallAudioRoute> = emptyList(),
    val error: String? = null
)
