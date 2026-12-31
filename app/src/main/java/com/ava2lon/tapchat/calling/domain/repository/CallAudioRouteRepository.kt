package com.ava2lon.tapchat.calling.domain.repository

import kotlinx.coroutines.flow.Flow

enum class CallAudioRouteType { EARPIECE, SPEAKER, BLUETOOTH, WIRED_HEADSET, UNKNOWN }

data class CallAudioRoute(
    val id: String,
    val type: CallAudioRouteType,
    val displayName: String,
    val isSelected: Boolean
)

interface CallAudioRouteRepository {
    fun observeRoutes(): Flow<List<CallAudioRoute>>
    suspend fun startCallAudio()
    suspend fun stopCallAudio()
    suspend fun selectRoute(routeId: String)
}
