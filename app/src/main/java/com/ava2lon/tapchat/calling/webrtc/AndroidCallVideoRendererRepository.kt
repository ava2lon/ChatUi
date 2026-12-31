package com.ava2lon.tapchat.calling.webrtc

import com.ava2lon.tapchat.calling.media.CallVideoRendererRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import livekit.org.webrtc.SurfaceViewRenderer

@Singleton
class AndroidCallVideoRendererRepository @Inject constructor(
    private val webRtc: WebRtcRepositoryImpl,
    private val groupSfu: MeteredGroupSfuSessionManager
) : CallVideoRendererRepository {
    override suspend fun attachLocalRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) groupSfu.attachLocalRenderer(callId, renderer)
        else webRtc.attachLocalRenderer(callId, renderer)
    }

    override suspend fun attachRemoteRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) groupSfu.attachRemoteRenderer(callId, renderer)
        else webRtc.attachRemoteRenderer(callId, renderer)
    }

    override suspend fun attachRemoteTrackRenderer(callId: UUID, trackId: String, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) groupSfu.attachRemoteTrackRenderer(callId, trackId, renderer)
        else webRtc.attachRemoteRenderer(callId, renderer)
    }

    override suspend fun detachRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) groupSfu.detachRenderer(callId, renderer)
        else webRtc.detachRenderer(callId, renderer)
    }
}
