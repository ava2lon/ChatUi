package com.ava2lon.tapchat.feature.calls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.calling.domain.model.CallEndReason
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallState
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRouteRepository
import com.ava2lon.tapchat.calling.domain.repository.CallNotificationRepository
import com.ava2lon.tapchat.calling.domain.repository.CallRepository
import com.ava2lon.tapchat.calling.media.CallVideoRendererRepository
import com.ava2lon.tapchat.calling.domain.session.CallSessionCoordinator
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.auth.auth
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import livekit.org.webrtc.SurfaceViewRenderer
import livekit.org.webrtc.VideoTrack

@HiltViewModel
class ActiveCallViewModel @Inject constructor(
    private val calls: CallRepository,
    private val coordinator: CallSessionCoordinator,
    private val audioRoutes: CallAudioRouteRepository,
    private val notifications: CallNotificationRepository,
    private val supabaseProvider: SupabaseClientProvider,
    private val videoRenderers: CallVideoRendererRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow(ActiveCallUiState())
    val uiState = mutableState.asStateFlow()
    private var boundCallId: UUID? = null

    fun bind(callId: UUID) {
        if (boundCallId == callId) return
        boundCallId = callId
        viewModelScope.launch {
            val currentUser = supabaseProvider.client?.auth?.currentSessionOrNull()?.user?.id
            var groupTrackObserverStarted = false
            calls.observeCall(callId).collect { call ->
                mutableState.update {
                    it.copy(
                        callId = callId,
                        call = call,
                        isCurrentUserCaller = call?.initiatedBy?.toString() == currentUser,
                        isLoading = false
                    )
                }
                if (call?.scope == CallScope.GROUP && !groupTrackObserverStarted) {
                    groupTrackObserverStarted = true
                    if (coordinator.hasGroupSfuSession(callId)) {
                        mutableState.update {
                            it.copy(remoteVideoTrackIds = coordinator.groupRemoteVideoTrackIds(callId))
                        }
                    }
                    viewModelScope.launch {
                        coordinator.observeGroupRemoteTracks(callId).collect { track ->
                            val video = track as? VideoTrack ?: return@collect
                            mutableState.update { current ->
                                current.copy(remoteVideoTrackIds = (current.remoteVideoTrackIds + video.id()).distinct())
                            }
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            audioRoutes.observeRoutes().collect { routes ->
                mutableState.update { it.copy(routes = routes) }
            }
        }
    }

    fun acceptIncoming() = launchAction {
        val id = requireNotNull(boundCallId)
        coordinator.acceptIncoming(id)
        notifications.cancelCallNotification(id)
    }

    fun rejectIncoming() = launchAction {
        val id = requireNotNull(boundCallId)
        coordinator.rejectIncoming(id)
    }

    fun cancelOrEnd() = launchAction {
        val id = requireNotNull(boundCallId)
        val call = calls.getCall(id) ?: return@launchAction
        if (call.state == CallState.RINGING && call.initiatedBy.toString() == currentUserId()) {
            coordinator.cancelOutgoing(id)
        } else {
            coordinator.endCall(id)
        }
    }

    fun toggleMicrophone() = launchAction {
        val id = requireNotNull(boundCallId)
        val next = !mutableState.value.microphoneEnabled
        coordinator.setMicrophoneEnabled(id, next)
        mutableState.update { it.copy(microphoneEnabled = next) }
    }

    fun toggleCamera() = launchAction {
        val id = requireNotNull(boundCallId)
        val next = !mutableState.value.cameraEnabled
        coordinator.setCameraEnabled(id, next)
        mutableState.update { it.copy(cameraEnabled = next) }
    }

    fun switchCamera() = launchAction {
        coordinator.switchCamera(requireNotNull(boundCallId))
    }

    fun selectRoute(routeId: String) = launchAction {
        coordinator.selectAudioRoute(routeId)
    }

    fun attachLocalVideoRenderer(renderer: SurfaceViewRenderer) = launchAction {
        videoRenderers.attachLocalRenderer(requireNotNull(boundCallId), renderer)
    }

    fun attachRemoteVideoRenderer(renderer: SurfaceViewRenderer) = launchAction {
        videoRenderers.attachRemoteRenderer(requireNotNull(boundCallId), renderer)
    }

    fun attachRemoteVideoRenderer(trackId: String, renderer: SurfaceViewRenderer) = launchAction {
        videoRenderers.attachRemoteTrackRenderer(requireNotNull(boundCallId), trackId, renderer)
    }

    fun detachVideoRenderer(renderer: SurfaceViewRenderer) {
        val callId = boundCallId ?: return
        viewModelScope.launch {
            runCatching { videoRenderers.detachRenderer(callId, renderer) }
        }
    }

    private suspend fun currentUserId() = supabaseProvider.client?.auth?.currentSessionOrNull()?.user?.id

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(error = null) }
            runCatching { block() }.onFailure { error ->
                mutableState.update { it.copy(error = error.message ?: "Call action failed.") }
            }
        }
    }
}
