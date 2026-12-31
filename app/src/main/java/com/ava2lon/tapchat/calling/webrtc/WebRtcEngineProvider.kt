package com.ava2lon.tapchat.calling.webrtc

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import livekit.org.webrtc.DefaultVideoDecoderFactory
import livekit.org.webrtc.DefaultVideoEncoderFactory
import livekit.org.webrtc.EglBase
import livekit.org.webrtc.PeerConnectionFactory

/**
 * Process-wide WebRTC resources shared by direct and group-call sessions.
 * Keeping one factory/EGL context avoids duplicate native WebRTC initialization.
 */
@Singleton
class WebRtcEngineProvider @Inject constructor(
    @ApplicationContext context: Context
) {
    val eglBase: EglBase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EglBase.create()
    }

    val factory: PeerConnectionFactory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(
                context.applicationContext
            ).createInitializationOptions()
        )
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(
                DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
            )
            .setVideoDecoderFactory(
                DefaultVideoDecoderFactory(eglBase.eglBaseContext)
            )
            .createPeerConnectionFactory()
    }
}
