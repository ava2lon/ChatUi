package com.ava2lon.tapchat.calling.webrtc

import com.ava2lon.tapchat.calling.media.CallVideoRendererRepository
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import livekit.org.webrtc.SurfaceViewRenderer

@Singleton
class AndroidCallVideoRendererRepository @Inject constructor(
    private val webRtc: WebRtcRepositoryImpl,
    private val groupSfu: MeteredGroupSfuSessionManager
) : CallVideoRendererRepository {
    private val groupRendererOwners = ConcurrentHashMap<SurfaceViewRenderer, UUID>()
    override suspend fun attachLocalRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) {
            groupSfu.attachLocalRenderer(callId, renderer)
            groupRendererOwners[renderer] = callId
        } else webRtc.attachLocalRenderer(callId, renderer)
    }

    override suspend fun attachRemoteRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) {
            groupSfu.attachRemoteRenderer(callId, renderer)
            groupRendererOwners[renderer] = callId
        } else webRtc.attachRemoteRenderer(callId, renderer)
    }

    override suspend fun attachRemoteTrackRenderer(callId: UUID, trackId: String, renderer: SurfaceViewRenderer) {
        if (groupSfu.hasSession(callId)) {
            groupSfu.attachRemoteTrackRenderer(callId, trackId, renderer)
            groupRendererOwners[renderer] = callId
        } else webRtc.attachRemoteRenderer(callId, renderer)
    }

    override suspend fun detachRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        if (groupRendererOwners.remove(renderer) != null || groupSfu.hasSession(callId)) {
            groupSfu.detachRenderer(callId, renderer)
        } else webRtc.detachRenderer(callId, renderer)
    }
}
