package com.ava2lon.tapchat.calling.webrtc

import android.content.Context
import com.ava2lon.tapchat.calling.domain.model.CallSignal
import com.ava2lon.tapchat.calling.domain.model.CallSignalDraft
import com.ava2lon.tapchat.calling.domain.model.CallSignalType
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.model.IceServer
import com.ava2lon.tapchat.calling.domain.model.WebRtcEvent
import com.ava2lon.tapchat.calling.domain.repository.CallSignalingRepository
import com.ava2lon.tapchat.calling.domain.repository.WebRtcRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import livekit.org.webrtc.AudioSource
import livekit.org.webrtc.AudioTrack
import livekit.org.webrtc.Camera2Enumerator
import livekit.org.webrtc.Camera1Enumerator
import livekit.org.webrtc.CameraVideoCapturer
import livekit.org.webrtc.DefaultVideoDecoderFactory
import livekit.org.webrtc.DefaultVideoEncoderFactory
import livekit.org.webrtc.EglBase
import livekit.org.webrtc.IceCandidate
import livekit.org.webrtc.MediaConstraints
import livekit.org.webrtc.PeerConnection
import livekit.org.webrtc.PeerConnectionFactory
import livekit.org.webrtc.RtpReceiver
import livekit.org.webrtc.SdpObserver
import livekit.org.webrtc.SessionDescription
import livekit.org.webrtc.SurfaceTextureHelper
import livekit.org.webrtc.SurfaceViewRenderer
import livekit.org.webrtc.VideoSource
import livekit.org.webrtc.VideoTrack
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns one direct-call PeerConnection per call ID. Signaling payloads are only ever sent
 * through the authenticated CallSignalingRepository; media never traverses Supabase.
 */
private const val MAX_SEEN_SIGNAL_IDS = 4096

@Singleton
class WebRtcRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val signaling: CallSignalingRepository,
    private val supabaseProvider: SupabaseClientProvider
) : WebRtcRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessions = mutableMapOf<UUID, Session>()
    private val eventStreams = ConcurrentHashMap<UUID, MutableSharedFlow<WebRtcEvent>>()
    private val mutex = Mutex()
    private val eglBase: EglBase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { EglBase.create() }
    private val factory: PeerConnectionFactory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions()
        )
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }

    override fun observeEvents(callId: UUID): Flow<WebRtcEvent> =
        eventStream(callId).asSharedFlow()

    override suspend fun createSession(callId: UUID, callType: CallType, iceServers: List<IceServer>) {
        mutex.withLock {
            check(!sessions.containsKey(callId)) { "A WebRTC session already exists for this call." }
            val rtcServers = iceServers.flatMap { server ->
                server.urls.map { url ->
                    val builder = PeerConnection.IceServer.builder(url)
                    if (!server.username.isNullOrBlank()) builder.setUsername(server.username)
                    if (!server.credential.isNullOrBlank()) builder.setPassword(server.credential)
                    builder.createIceServer()
                }
            }
            require(rtcServers.isNotEmpty()) { "At least one authenticated ICE server is required." }

            val session = Session(callId, eventStream(callId))
            val constraints = MediaConstraints()
            val audioSource = factory.createAudioSource(constraints)
            val audioTrack = factory.createAudioTrack("tapchat-audio-$callId", audioSource)
            session.audioSource = audioSource
            session.audioTrack = audioTrack

            if (callType == CallType.VIDEO) {
                runCatching {
                    val capturer = createCameraCapturer() ?: error("No supported camera capturer is available.")
                    val videoSource = factory.createVideoSource(false)
                    val textureHelper = SurfaceTextureHelper.create("TapChatCamera-$callId", eglBase.eglBaseContext)
                    capturer.initialize(textureHelper, context.applicationContext, videoSource.capturerObserver)
                    capturer.startCapture(1280, 720, 24)
                    val videoTrack = factory.createVideoTrack("tapchat-video-$callId", videoSource)
                    session.cameraCapturer = capturer
                    session.videoSource = videoSource
                    session.textureHelper = textureHelper
                    session.videoTrack = videoTrack
                }.onFailure {
                    session.events.tryEmit(WebRtcEvent.VideoUnavailable)
                }
            }

            val rtcConfig = PeerConnection.RTCConfiguration(rtcServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
                iceTransportsType = PeerConnection.IceTransportsType.ALL
            }
            val peer = factory.createPeerConnection(rtcConfig, observer(session))
                ?: throw IllegalStateException("WebRTC could not create a PeerConnection.")
            session.peerConnection = peer
            peer.addTrack(audioTrack, listOf("tapchat-stream-$callId"))
            session.videoTrack?.let { peer.addTrack(it, listOf("tapchat-stream-$callId")) }
            sessions[callId] = session
            session.signalJob = scope.launch {
                signaling.observeCall(callId).collect { signal -> handleSignal(session, signal) }
            }
            session.events.emit(WebRtcEvent.Connecting)
        }
    }

    override suspend fun createOffer(callId: UUID) {
        val session = requireSession(callId)
        val offer = createDescription(session, offer = true, iceRestart = false)
        setLocalDescription(session, offer)
        sendDescription(callId, CallSignalType.SDP_OFFER, offer.description)
    }

    override suspend fun acceptOffer(callId: UUID, sdp: String) {
        val session = requireSession(callId)
        setRemoteDescription(session, SessionDescription(SessionDescription.Type.OFFER, sdp))
        val answer = createDescription(session, offer = false, iceRestart = false)
        setLocalDescription(session, answer)
        sendDescription(callId, CallSignalType.SDP_ANSWER, answer.description)
    }

    override suspend fun acceptAnswer(callId: UUID, sdp: String) {
        setRemoteDescription(requireSession(callId), SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    override suspend fun addIceCandidate(callId: UUID, candidate: String, sdpMid: String?, sdpMLineIndex: Int) {
        val session = requireSession(callId)
        val iceCandidate = IceCandidate(sdpMid, sdpMLineIndex, candidate)
        val peer = checkNotNull(session.peerConnection)
        if (peer.remoteDescription == null) {
            session.pendingCandidates += iceCandidate
        } else {
            check(peer.addIceCandidate(iceCandidate)) { "WebRTC rejected the remote ICE candidate." }
        }
    }

    override suspend fun restartIce(callId: UUID) {
        val session = requireSession(callId)
        val peer = checkNotNull(session.peerConnection)
        peer.restartIce()
        val offer = createDescription(session, offer = true, iceRestart = true)
        setLocalDescription(session, offer)
        sendDescription(callId, CallSignalType.ICE_RESTART, offer.description)
    }

    override suspend fun setMicrophoneEnabled(callId: UUID, enabled: Boolean) {
        requireSession(callId).audioTrack?.setEnabled(enabled)
    }

    override suspend fun setCameraEnabled(callId: UUID, enabled: Boolean) {
        val track = requireSession(callId).videoTrack
            ?: throw IllegalStateException("Video capture is unavailable; continue as an audio-only call.")
        track.setEnabled(enabled)
    }

    override suspend fun switchCamera(callId: UUID) {
        val capturer = requireSession(callId).cameraCapturer
            ?: throw IllegalStateException("Camera is not active for this call.")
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
        mutex.withLock {
            val session = sessions[callId] ?: error("No WebRTC session for call $callId.")
            check(session.localRenderer == null) { "A local video renderer is already attached." }
            renderer.init(eglBase.eglBaseContext, null)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(true)
            session.localRenderer = renderer
            session.videoTrack?.addSink(renderer)
        }
    }

    suspend fun attachRemoteRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        mutex.withLock {
            val session = sessions[callId] ?: error("No WebRTC session for call $callId.")
            check(session.remoteRenderer == null) { "A remote video renderer is already attached." }
            renderer.init(eglBase.eglBaseContext, null)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(false)
            session.remoteRenderer = renderer
            session.remoteVideoTrack?.addSink(renderer)
        }
    }

    suspend fun detachRenderer(callId: UUID, renderer: SurfaceViewRenderer) {
        mutex.withLock {
            sessions[callId]?.let { session ->
                if (session.localRenderer === renderer) {
                    session.videoTrack?.removeSink(renderer)
                    session.localRenderer = null
                }
                if (session.remoteRenderer === renderer) {
                    session.remoteVideoTrack?.removeSink(renderer)
                    session.remoteRenderer = null
                }
            }
        }
        renderer.release()
    }

    override suspend fun closeSession(callId: UUID) {
        val session = mutex.withLock { sessions.remove(callId) } ?: return
        session.videoTrack?.let { track -> session.localRenderer?.let(track::removeSink) }
        session.remoteVideoTrack?.let { track -> session.remoteRenderer?.let(track::removeSink) }
        session.localRenderer = null
        session.remoteRenderer = null
        session.signalJob?.cancel()
        session.cameraCapturer?.let { capturer ->
            runCatching { capturer.stopCapture() }
            runCatching { capturer.dispose() }
        }
        session.peerConnection?.close()
        session.peerConnection?.dispose()
        session.audioTrack?.dispose()
        session.audioSource?.dispose()
        session.videoTrack?.dispose()
        session.videoSource?.dispose()
        session.textureHelper?.dispose()

    }

    private fun eventStream(callId: UUID): MutableSharedFlow<WebRtcEvent> =
        eventStreams.getOrPut(callId) { MutableSharedFlow(extraBufferCapacity = 32) }

    private suspend fun requireSession(callId: UUID): Session =
        mutex.withLock { sessions[callId] ?: error("No WebRTC session for call $callId.") }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = if (Camera2Enumerator.isSupported(context)) {
            Camera2Enumerator(context)
        } else {
            Camera1Enumerator(true)
        }
        val names = enumerator.deviceNames
        val selected = names.firstOrNull { enumerator.isFrontFacing(it) }
            ?: names.firstOrNull { enumerator.isBackFacing(it) }
            ?: return null
        return enumerator.createCapturer(selected, null)
    }

    private fun observer(session: Session) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            scope.launch {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> session.events.emit(WebRtcEvent.Connected)
                    PeerConnection.IceConnectionState.DISCONNECTED,
                    PeerConnection.IceConnectionState.CHECKING -> session.events.emit(WebRtcEvent.Reconnecting)
                    PeerConnection.IceConnectionState.FAILED -> session.events.emit(WebRtcEvent.Failed("ICE connection failed."))
                    else -> Unit
                }
            }
        }
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
        override fun onIceCandidate(candidate: IceCandidate) {
            scope.launch {
                runCatching {
                    signaling.send(
                        CallSignalDraft(
                            callId = session.callId,
                            eventId = UUID.randomUUID(),
                            type = CallSignalType.ICE_CANDIDATE,
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid,
                            sdpMLineIndex = candidate.sdpMLineIndex
                        )
                    )
                }.onFailure { session.events.emit(WebRtcEvent.Failed("ICE candidate delivery failed.")) }
            }
        }
        override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) = Unit
        override fun onAddStream(stream: livekit.org.webrtc.MediaStream) = Unit
        override fun onRemoveStream(stream: livekit.org.webrtc.MediaStream) = Unit
        override fun onDataChannel(channel: livekit.org.webrtc.DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out livekit.org.webrtc.MediaStream>) {
            val track = receiver.track() as? VideoTrack ?: return
            session.remoteVideoTrack = track
            session.remoteRenderer?.let(track::addSink)
        }
        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            if (state == PeerConnection.PeerConnectionState.FAILED) {
                scope.launch { session.events.emit(WebRtcEvent.Failed("Peer connection failed.")) }
            }
        }
    }

    private suspend fun handleSignal(session: Session, signal: CallSignal) {
        if (signal.callId != session.callId) return
        val currentUserId = supabaseProvider.client?.auth?.currentSessionOrNull()?.user?.id
        if (currentUserId != null && signal.actorId.toString() == currentUserId) return
        if (!session.seenEventIds.add(signal.eventId)) return
        if (session.seenEventIds.size > MAX_SEEN_SIGNAL_IDS) {
            session.seenEventIds.remove(session.seenEventIds.first())
        }
        val sequenceKey = "${signal.actorId}:${signal.deviceId}"
        session.lastSequenceByDevice[sequenceKey] = maxOf(
            session.lastSequenceByDevice[sequenceKey] ?: 0L,
            signal.sequence
        )
        when (signal.type) {
            CallSignalType.SDP_OFFER -> signal.sdp?.let { acceptOffer(session.callId, it) }
            CallSignalType.SDP_ANSWER -> signal.sdp?.let { acceptAnswer(session.callId, it) }
            CallSignalType.ICE_CANDIDATE -> {
                val candidate = signal.candidate ?: return
                addIceCandidate(session.callId, candidate, signal.sdpMid, signal.sdpMLineIndex ?: 0)
            }
            CallSignalType.ICE_RESTART -> signal.sdp?.let { acceptOffer(session.callId, it) }
            else -> Unit
        }
    }

    private suspend fun sendDescription(callId: UUID, type: CallSignalType, sdp: String) {
        signaling.send(CallSignalDraft(callId, UUID.randomUUID(), type = type, sdp = sdp))
    }

    private suspend fun createDescription(session: Session, offer: Boolean, iceRestart: Boolean): SessionDescription =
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
                    if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException(error)))
                }
                override fun onSetFailure(error: String) = Unit
            }
            val peer = checkNotNull(session.peerConnection)
            if (offer) peer.createOffer(observer, constraints) else peer.createAnswer(observer, constraints)
        }

    private suspend fun setLocalDescription(session: Session, description: SessionDescription) {
        setDescription(session, description, local = true)
    }

    private suspend fun setRemoteDescription(session: Session, description: SessionDescription) {
        setDescription(session, description, local = false)
    }

    private suspend fun setDescription(session: Session, description: SessionDescription, local: Boolean) {
        suspendCancellableCoroutine { continuation ->
            val observer = object : SdpObserver {
                override fun onCreateSuccess(value: SessionDescription) = Unit
                override fun onSetSuccess() {
                    if (!local) {
                        session.remoteDescriptionSet = true
                        session.pendingCandidates.toList().forEach { candidate ->
                            session.peerConnection?.addIceCandidate(candidate)
                        }
                        session.pendingCandidates.clear()
                    }
                    if (continuation.isActive) continuation.resume(Unit) {}
                }
                override fun onCreateFailure(error: String) = Unit
                override fun onSetFailure(error: String) {
                    if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException(error)))
                }
            }
            val peer = checkNotNull(session.peerConnection)
            if (local) peer.setLocalDescription(observer, description)
            else peer.setRemoteDescription(observer, description)
        }
    }

    private class Session(val callId: UUID, val events: MutableSharedFlow<WebRtcEvent>) {
        var peerConnection: PeerConnection? = null
        var audioSource: AudioSource? = null
        var audioTrack: AudioTrack? = null
        var videoSource: VideoSource? = null
        var videoTrack: VideoTrack? = null
        var remoteVideoTrack: VideoTrack? = null
        var localRenderer: SurfaceViewRenderer? = null
        var remoteRenderer: SurfaceViewRenderer? = null
        var cameraCapturer: CameraVideoCapturer? = null
        var textureHelper: SurfaceTextureHelper? = null
        var signalJob: kotlinx.coroutines.Job? = null
        var remoteDescriptionSet: Boolean = false
        val pendingCandidates = mutableListOf<IceCandidate>()
        val lastSequenceByDevice = mutableMapOf<String, Long>()
        val seenEventIds = linkedSetOf<UUID>()
    }
}
