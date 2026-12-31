package com.ava2lon.tapchat.calling.media

import java.util.UUID
import livekit.org.webrtc.SurfaceViewRenderer

/**
 * Presentation-facing renderer lifecycle. WebRTC tracks and EGL ownership remain in the
 * calling implementation; Compose only supplies and releases Android renderer views.
 */
interface CallVideoRendererRepository {
    suspend fun attachLocalRenderer(callId: UUID, renderer: SurfaceViewRenderer)
    suspend fun attachRemoteRenderer(callId: UUID, renderer: SurfaceViewRenderer)
    suspend fun attachRemoteTrackRenderer(callId: UUID, trackId: String, renderer: SurfaceViewRenderer)
    suspend fun detachRenderer(callId: UUID, renderer: SurfaceViewRenderer)
}
