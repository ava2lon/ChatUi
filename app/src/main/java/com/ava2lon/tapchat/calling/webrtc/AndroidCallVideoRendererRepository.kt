package com.ava2lon.tapchat.calling.webrtc

import com.ava2lon.tapchat.calling.media.CallVideoRendererRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import livekit.org.webrtc.SurfaceViewRenderer

@Singleton
class AndroidCallVideoRendererRepository @Inject constructor(
    private val webRtc: WebRtcRepositoryImpl
) : CallVideoRendererRepository {
    override suspend fun attachLocalRenderer(callId: UUID, renderer: SurfaceViewRenderer) =
        webRtc.attachLocalRenderer(callId, renderer)

    override suspend fun attachRemoteRenderer(callId: UUID, renderer: SurfaceViewRenderer) =
        webRtc.attachRemoteRenderer(callId, renderer)

    override suspend fun detachRenderer(callId: UUID, renderer: SurfaceViewRenderer) =
        webRtc.detachRenderer(callId, renderer)
}
