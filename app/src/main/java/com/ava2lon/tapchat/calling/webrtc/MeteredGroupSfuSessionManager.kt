package com.ava2lon.tapchat.calling.webrtc

import android.content.Context
import com.ava2lon.tapchat.calling.data.remote.SfuPublishedTrack
import com.ava2lon.tapchat.calling.data.remote.SfuRemoteTrackReference
import com.ava2lon.tapchat.calling.data.remote.SfuSessionDescription
import com.ava2lon.tapchat.calling.data.remote.SupabaseMeteredGroupSfuRepository
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.model.CallConnectionState
import com.ava2lon.tapchat.calling.domain.model.IceServer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import livekit.org.webrtc.AudioSource
import livekit.org.webrtc.AudioTrack
import livekit.org.webrtc.Camera1Enumerator
import livekit.org.webrtc.Camera2Enumerator
import livekit.org.webrtc.CameraVideoCapturer
import livekit.org.webrtc.IceCandidate
import livekit.org.webrtc.MediaConstraints
import livekit.org.webrtc.MediaStreamTrack
import livekit.org.webrtc.PeerConnection
import livekit.org.webrtc.RtpTransceiver
import livekit.org.webrtc.SdpObserver
import livekit.org.webrtc.SessionDescription
import livekit.org.webrtc.SurfaceViewRenderer
import livekit.org.webrtc.SurfaceTextureHelper
import livekit.org.webrtc.VideoSource
import livekit.org.webrtc.VideoTrack
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Owns one WebRTC PeerConnection per local device for a group call.
 * Metered handles media routing; Supabase is used only for trusted control-plane requests.
 */
@Singleton
class MeteredGroupSfuSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: WebRtcEngineProvider,
    private val sfu: SupabaseMeteredGroupSfuRepository
) {
    private val sessions = ConcurrentHashMap<UUID, Session>()
    private val remoteTrackStreams = ConcurrentHashMap<UUID, MutableSharedFlow<MediaStreamTrack>>()

    suspend fun start(callId: UUID, callType: CallType, iceServers: List<IceServer>) {
        require(iceServers.isNotEmpty()) { "Authenticated ICE servers are required." }
        check(!sessions.containsKey(callId)) { "A group SFU session already exists for this call." }

        val rtcServers = iceServers.flatMap { server ->
            server.urls.map { url ->
                PeerConnection.IceServer.builder(url).apply {
                    server.username?.takeIf(String::isNotBlank)?.let(::setUsername)
                    server.credential?.takeIf(String::isNotBlank)?.let(::setPassword)
                }.createIceServer()
            }
        }
        require(rtcServers.isNotEmpty()) { "No usable ICE server URLs were provided." }

        val session = Session(callId, remoteTrackStream(callId))
        // Reserve the call ID before allocating native/provider resources. This prevents
        // concurrent start() calls from creating two remote SFU sessions for one call.
        check(sessions.putIfAbsent(callId, session) == null) {
            "A group SFU session was concurrently created for this call."
        }
        session.lifecycleMutex.withLock {
            try {
                val config = PeerConnection.RTCConfiguration(rtcServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }
            val peer = engine.factory.createPeerConnection(config, observer(session))
                ?: error("WebRTC could not create a group-call PeerConnection.")
            session.peer = peer

            session.audioTransceiver = peer.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
            ) ?: error("Unable to create the group audio transceiver.")
            if (callType == CallType.VIDEO) {
                session.videoTransceiver = peer.addTransceiver(
                    MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                    RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
                ) ?: error("Unable to create the group video transceiver.")
            }

            val initialOffer = createDescription(peer, offer = true)
            setDescription(peer, initialOffer, local = true)
            val created = sfu.createSession(
                callId,
                SfuSessionDescription("offer", initialOffer.description)
            )
            require(created.sessionId.isNotBlank())
            setDescription(
                peer,
                SessionDescription(SessionDescription.Type.ANSWER, created.sessionDescription.sdp),
                local = false
            )
            session.providerSessionId = created.sessionId

            val audioSource = engine.factory.createAudioSource(MediaConstraints())
            session.audioSource = audioSource
            val audioTrack = engine.factory.createAudioTrack("tapchat-group-audio-$callId", audioSource)
            session.audioTrack = audioTrack
            check(session.audioTransceiver?.sender?.setTrack(audioTrack, false) == true) {
                "Unable to attach the group audio track."
            }

            if (callType == CallType.VIDEO) attachCamera(session)

            publishLocalTracks(session)
            } catch (failure: Throwable) {
                sessions.remove(callId, session)
                remoteTrackStreams.remove(callId)
                dispose(session)
                throw failure
            }
        }
    }

    fun hasSession(callId: UUID): Boolean = sessions.containsKey(callId)

    fun remoteVideoTrackIds(callId: UUID): List<String> =
        requireSession(callId).remoteVideoTracks.keys.toList()

    fun observeConnectionStates(callId: UUID): Flow<CallConnectionState> =
        requireSession(callId).connectionStates.asStateFlow()

    fun observeRemoteTracks(callId: UUID): Flow<MediaStreamTrack> = remoteTrackStream(callId).asSharedFlow()

    suspend fun refreshSubscriptions(callId: UUID) {
        val session = requireSession(callId)
        session.negotiationMutex.withLock {
            val sessionId = checkNotNull(session.providerSessionId)
            val remote = sfu.listTracks(callId).tracks
                .filter { it.sessionId != sessionId }
                .filter { "${it.sessionId}:${it.trackId}" !in session.subscribedTrackKeys }
                .distinctBy { "${it.sessionId}:${it.trackId}" }
            if (remote.isEmpty()) return
            val response = sfu.subscribeTracks(
                callId,
                sessionId,
                remote.map { SfuRemoteTrackReference(it.sessionId, it.trackId) }
            )
            val result = checkNotNull(response.result) { "Metered subscribe response was empty." }
            val offer = result["sessionDescription"]?.jsonObject
                ?: error("Metered subscribe response did not contain an SDP offer.")
            val offerSdp = offer["sdp"]?.jsonPrimitive?.contentOrNull
                ?: error("Metered subscribe response contained no SDP.")
            val offerType = offer["type"]?.jsonPrimitive?.content
            require(offerType == "offer") { "Metered subscribe response was not an SDP offer." }

            val peer = checkNotNull(session.peer)
            setDescription(peer, SessionDescription(SessionDescription.Type.OFFER, offerSdp), local = false)
            val answer = createDescription(peer, offer = false)
            setDescription(peer, answer, local = true)
            sfu.renegotiate(
                callId,
                sessionId,
                SfuSessionDescription("answer", answer.description)
            )
            remote.forEach { session.subscribedTrackKeys += "${it.sessionId}:${it.trackId}" }
        }
    }

    suspend fun restartIce(callId: UUID) {
        val session = requireSession(callId)
        session.negotiationMutex.withLock {
            val peer = checkNotNull(session.peer)
            peer.restartIce()
            val offer = createDescription(peer, offer = true, iceRestart = true)
            setDescription(peer, offer, local = true)
            val localTracks = buildList {
                val audio = checkNotNull(session.audioTrack)
                val audioMid = session.audioTransceiver?.mid
                    ?: error("Audio transceiver MID is unavailable during ICE restart.")
                add(SfuPublishedTrack(audio.id(), audioMid, "microphone"))
                session.videoTrack?.let { video ->
                    val videoMid = session.videoTransceiver?.mid
                        ?: error("Video transceiver MID is unavailable during ICE restart.")
                    add(SfuPublishedTrack(video.id(), videoMid, "camera"))
                }
            }
            val response = sfu.publishTracks(
                callId,
                checkNotNull(session.providerSessionId),
                localTracks,
                SfuSessionDescription("offer", offer.description)
            )
            val result = checkNotNull(response.result) { "Metered ICE restart response was empty." }
            val answer = result["sessionDescription"]?.jsonObject
                ?: error("Metered ICE restart response did not contain an SDP answer.")
            val answerSdp = answer["sdp"]?.jsonPrimitive?.content
                ?: error("Metered ICE restart response contained no SDP.")
            require(answer["type"]?.jsonPrimitive?.content == "answer") {
                "Metered ICE restart response was not an SDP answer."
            }
            setDescription(peer, SessionDescription(SessionDescription.Type.ANSWER, answerSdp), local = false)
        }
    }

    suspend fun setMicrophoneEnabled(callId: UUID, enabled: Boolean) {
        requireSession(callId).audioTrack?.setEnabled(enabled)
            ?: error("Group audio track is not initialized.")
    }

    suspend fun setCameraEnabled(callId: UUID, enabled: Boolean) {
        requireSession(callId).videoTrack?.setEnabled(enabled)
            ?: error("Group video capture is not initialized.")
    }

    suspend fun switchCamera(callId: UUID) {
        val capturer = requireSession(callId).cameraCapturer
            ?: error("Group camera capture is not initialized.")
        suspendCancellableCoroutine<Unit> { continuation ->
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                    if (continuation.isActive) continuation.resume(Unit) {}
                }
                override fun onCameraSwitchError(errorDescription: String?) {
                    if (continuation.isActive) continuation.resumeWith(
                        Result.failure(IllegalStateException(errorDescription ?: "Camera switch failed."))
                    )
                }
            })
        }
    }

    suspend fun attachLocalRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        val session = requireSession(callId)
        synchronized(session) {
            check(session.localRenderer == null) { "A group local renderer is already attached." }
            renderer.init(engine.eglBase.eglBaseContext, null)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(true)
            session.localRenderer = renderer
            session.videoTrack?.addSink(renderer)
        }
    }

    suspend fun attachRemoteRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        val session = requireSession(callId)
        val trackId = session.remoteVideoTracks.keys.firstOrNull()
        if (trackId != null) attachRemoteTrackRenderer(callId, trackId, renderer)
        else {
            synchronized(session) {
                check(session.pendingRemoteRenderer == null) { "A group remote renderer is already attached." }
                renderer.init(engine.eglBase.eglBaseContext, null)
                renderer.setEnableHardwareScaler(true)
                renderer.setMirror(false)
                session.pendingRemoteRenderer = renderer
            }
        }
    }

    suspend fun attachRemoteTrackRenderer(callId: UUID, trackId: String, renderer: SurfaceViewRenderer) {
        val session = requireSession(callId)
        synchronized(session) {
            check(session.remoteRenderers[trackId] == null) { "A renderer is already attached to this remote track." }
            val track = session.remoteVideoTracks[trackId]
                ?: error("Remote video track is not available.")
            renderer.init(engine.eglBase.eglBaseContext, null)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(false)
            session.remoteRenderers[trackId] = renderer
            track.addSink(renderer)
        }
    }

    suspend fun detachRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        val session = sessions[callId]
        if (session != null) {
            synchronized(session) {
                if (session.localRenderer === renderer) {
                    session.videoTrack?.removeSink(renderer)
                    session.localRenderer = null
                }
                session.remoteRenderers.entries.removeAll { entry ->
                    if (entry.value === renderer) {
                        session.remoteVideoTracks[entry.key]?.removeSink(renderer)
                        true
                    } else false
                }
                if (session.pendingRemoteRenderer === renderer) session.pendingRemoteRenderer = null
            }
        }
        renderer.release()
    }

    suspend fun close(callId: UUID) {
        val session = sessions.remove(callId) ?: return
        // Wait for startup to finish before disposing native resources. start() holds this
        // lifecycle lock from reservation through provider negotiation and local publishing.
        session.lifecycleMutex.withLock {
            session.negotiationMutex.withLock { dispose(session) }
        }
        remoteTrackStreams.remove(callId)
    }

    private suspend fun publishLocalTracks(session: Session) {
        session.negotiationMutex.withLock {
            val peer = checkNotNull(session.peer)
            val tracks = buildList {
                val audio = checkNotNull(session.audioTrack)
                val audioMid = session.audioTransceiver?.mid
                    ?: error("Audio transceiver MID is unavailable.")
                add(SfuPublishedTrack(audio.id(), audioMid, "microphone"))

                session.videoTrack?.let { video ->
                    val videoMid = session.videoTransceiver?.mid
                        ?: error("Video transceiver MID is unavailable.")
                    add(SfuPublishedTrack(video.id(), videoMid, "camera"))
                }
            }
            val offer = createDescription(peer, offer = true)
            setDescription(peer, offer, local = true)
            val response = sfu.publishTracks(
                session.callId,
                checkNotNull(session.providerSessionId),
                tracks,
                SfuSessionDescription("offer", offer.description)
            )
            val result = checkNotNull(response.result) { "Metered publish response was empty." }
            val answer = result["sessionDescription"]?.jsonObject
                ?: error("Metered publish response did not contain an SDP answer.")
            val answerSdp = answer["sdp"]?.jsonPrimitive?.content
                ?: error("Metered publish response contained no SDP.")
            require(answer["type"]?.jsonPrimitive?.content == "answer") {
                "Metered publish response was not an SDP answer."
            }
            setDescription(peer, SessionDescription(SessionDescription.Type.ANSWER, answerSdp), local = false)
        }
    }

    private fun attachCamera(session: Session) {
        val enumerator = if (Camera2Enumerator.isSupported(context)) {
            Camera2Enumerator(context)
        } else {
            Camera1Enumerator(true)
        }
        val cameraName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: enumerator.deviceNames.firstOrNull { enumerator.isBackFacing(it) }
            ?: error("No supported camera is available.")
        val capturer = enumerator.createCapturer(cameraName, null)
            ?: error("Unable to create the group-call camera capturer.")
        session.cameraCapturer = capturer
        val source = engine.factory.createVideoSource(false)
        session.videoSource = source
        val texture = SurfaceTextureHelper.create(
            "TapChatGroupCamera-${session.callId}",
            engine.eglBase.eglBaseContext
        )
        session.textureHelper = texture
        capturer.initialize(texture, context.applicationContext, source.capturerObserver)
        capturer.startCapture(1280, 720, 24)
        val track = engine.factory.createVideoTrack("tapchat-group-video-${session.callId}", source)
        session.videoTrack = track
        check(session.videoTransceiver?.sender?.setTrack(track, false) == true) {
            error("Unable to attach the group video track.")
        }
    }

    private fun observer(session: Session) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            val mapped = when (state) {
                PeerConnection.IceConnectionState.CONNECTED,
                PeerConnection.IceConnectionState.COMPLETED -> CallConnectionState.CONNECTED
                PeerConnection.IceConnectionState.DISCONNECTED,
                PeerConnection.IceConnectionState.CHECKING -> CallConnectionState.DISCONNECTED
                PeerConnection.IceConnectionState.FAILED -> CallConnectionState.FAILED
                PeerConnection.IceConnectionState.CLOSED -> CallConnectionState.CLOSED
                else -> CallConnectionState.CONNECTING
            }
            session.connectionStates.value = mapped
        }
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
        override fun onIceCandidate(candidate: IceCandidate) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) = Unit
        override fun onAddStream(stream: livekit.org.webrtc.MediaStream) = Unit
        override fun onRemoveStream(stream: livekit.org.webrtc.MediaStream) = Unit
        override fun onDataChannel(channel: livekit.org.webrtc.DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
        override fun onAddTrack(
            receiver: livekit.org.webrtc.RtpReceiver,
            streams: Array<out livekit.org.webrtc.MediaStream>
        ) {
            receiver.track()?.let { track ->
                if (track is VideoTrack) {
                    session.remoteVideoTracks[track.id()] = track
                    session.remoteRenderers[track.id()]?.let(track::addSink)
                    session.pendingRemoteRenderer?.let { renderer ->
                        if (session.remoteRenderers.isEmpty()) {
                            session.remoteRenderers[track.id()] = renderer
                            session.pendingRemoteRenderer = null
                            track.addSink(renderer)
                        }
                    }
                }
                session.remoteTracks.tryEmit(track)
            }
        }
        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            val mapped = when (state) {
                PeerConnection.PeerConnectionState.CONNECTED -> CallConnectionState.CONNECTED
                PeerConnection.PeerConnectionState.DISCONNECTED -> CallConnectionState.DISCONNECTED
                PeerConnection.PeerConnectionState.FAILED -> CallConnectionState.FAILED
                PeerConnection.PeerConnectionState.CLOSED -> CallConnectionState.CLOSED
                PeerConnection.PeerConnectionState.CONNECTING -> CallConnectionState.CONNECTING
                else -> CallConnectionState.NEW
            }
            session.connectionStates.value = mapped
        }
    }

    private suspend fun createDescription(peer: PeerConnection, offer: Boolean, iceRestart: Boolean = false): SessionDescription =
        suspendCancellableCoroutine { continuation ->
            val constraints = MediaConstraints().apply {
                if (iceRestart) mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
            val observer = object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription) {
                    if (continuation.isActive) continuation.resume(description) {}
                }
                override fun onSetSuccess() = Unit
                override fun onCreateFailure(error: String) {
                    if (continuation.isActive) continuation.resumeWith(
                        Result.failure(IllegalStateException(error))
                    )
                }
                override fun onSetFailure(error: String) = Unit
            }
            if (offer) peer.createOffer(observer, constraints)
            else peer.createAnswer(observer, constraints)
        }

    private suspend fun setDescription(
        peer: PeerConnection,
        description: SessionDescription,
        local: Boolean
    ) {
        suspendCancellableCoroutine { continuation ->
            val observer = object : SdpObserver {
                override fun onCreateSuccess(value: SessionDescription) = Unit
                override fun onSetSuccess() {
                    if (continuation.isActive) continuation.resume(Unit) {}
                }
                override fun onCreateFailure(error: String) = Unit
                override fun onSetFailure(error: String) {
                    if (continuation.isActive) continuation.resumeWith(
                        Result.failure(IllegalStateException(error))
                    )
                }
            }
            if (local) peer.setLocalDescription(observer, description)
            else peer.setRemoteDescription(observer, description)
        }
    }

    private fun remoteTrackStream(callId: UUID): MutableSharedFlow<MediaStreamTrack> =
        remoteTrackStreams.getOrPut(callId) { MutableSharedFlow(replay = 32, extraBufferCapacity = 32) }

    private fun requireSession(callId: UUID): Session =
        requireNotNull(sessions[callId]) { "No group SFU session for call $callId." }

    private fun dispose(session: Session) {
        // Startup failure and a concurrent call teardown can both reach dispose().
        // Make native-resource release idempotent to avoid double-disposing WebRTC objects.
        synchronized(session) {
            if (session.disposed) return
            session.disposed = true
            session.cameraCapturer?.let {
                runCatching { it.stopCapture() }
                runCatching { it.dispose() }
            }
            session.localRenderer?.let { renderer -> session.videoTrack?.removeSink(renderer) }
            session.remoteRenderers.forEach { (trackId, renderer) ->
                session.remoteVideoTracks[trackId]?.removeSink(renderer)
            }
            session.localRenderer = null
            session.remoteRenderers.clear()
            session.pendingRemoteRenderer = null
            session.peer?.close()
            session.peer?.dispose()
            session.audioTrack?.dispose()
            session.audioSource?.dispose()
            session.videoTrack?.dispose()
            session.videoSource?.dispose()
            session.textureHelper?.dispose()
        }
    }

    private class Session(val callId: UUID, val remoteTracks: MutableSharedFlow<MediaStreamTrack>) {
        val lifecycleMutex = Mutex()
        val negotiationMutex = Mutex()
        @Volatile var disposed = false
        val connectionStates = MutableStateFlow(CallConnectionState.NEW)
        val remoteVideoTracks = ConcurrentHashMap<String, VideoTrack>()
        @Volatile var localRenderer: SurfaceViewRenderer? = null
        val remoteRenderers = ConcurrentHashMap<String, SurfaceViewRenderer>()
        @Volatile var pendingRemoteRenderer: SurfaceViewRenderer? = null
        val subscribedTrackKeys = mutableSetOf<String>()
        var peer: PeerConnection? = null
        var providerSessionId: String? = null
        var audioTransceiver: RtpTransceiver? = null
        var videoTransceiver: RtpTransceiver? = null
        var audioSource: AudioSource? = null
        var audioTrack: AudioTrack? = null
        var videoSource: VideoSource? = null
        var videoTrack: VideoTrack? = null
        var cameraCapturer: CameraVideoCapturer? = null
        var textureHelper: SurfaceTextureHelper? = null
    }
}
