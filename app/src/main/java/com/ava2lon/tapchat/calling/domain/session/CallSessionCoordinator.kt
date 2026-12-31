package com.ava2lon.tapchat.calling.domain.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.ava2lon.tapchat.calling.domain.model.Call
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallConnectionState
import com.ava2lon.tapchat.calling.domain.model.CallEndReason
import com.ava2lon.tapchat.calling.domain.model.CallState
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.model.WebRtcEvent
import com.ava2lon.tapchat.calling.domain.repository.CallAudioRouteRepository
import com.ava2lon.tapchat.calling.domain.repository.CallIceServerRepository
import com.ava2lon.tapchat.calling.domain.repository.CallMediaRepository
import com.ava2lon.tapchat.calling.domain.repository.CallNotificationRepository
import com.ava2lon.tapchat.calling.domain.repository.CallRepository
import com.ava2lon.tapchat.calling.domain.repository.CallTelecomRepository
import com.ava2lon.tapchat.calling.domain.repository.WebRtcRepository
import com.ava2lon.tapchat.calling.webrtc.MeteredGroupSfuSessionManager
import livekit.org.webrtc.MediaStreamTrack
import com.ava2lon.tapchat.calling.foreground.CallForegroundService
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Orchestrates backend-authoritative call lifecycle and local media resources.
 * This class never marks a call connected; only WebRTC connectivity reports can do that.
 */
@Singleton
class CallSessionCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val calls: CallRepository,
    private val media: CallMediaRepository,
    private val iceServers: CallIceServerRepository,
    private val webRtc: WebRtcRepository,
    private val groupSfu: MeteredGroupSfuSessionManager,
    private val audioRoutes: CallAudioRouteRepository,
    private val telecom: CallTelecomRepository,
    private val notifications: CallNotificationRepository,
    private val supabaseProvider: SupabaseClientProvider
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val setupMutex = Mutex()
    private val activeCallIds = mutableSetOf<UUID>()
    private val observerJobs = mutableMapOf<UUID, List<kotlinx.coroutines.Job>>()
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var lastAvailableNetwork: Network? = null
    private val restartJobs = mutableMapOf<UUID, kotlinx.coroutines.Job>()
    private val preferredMicrophoneState = mutableMapOf<UUID, Boolean>()

    fun observeCall(callId: UUID): Flow<Call?> = calls.observeCall(callId)
    fun observeWebRtcEvents(callId: UUID): Flow<WebRtcEvent> = webRtc.observeEvents(callId)
    fun observeGroupRemoteTracks(callId: UUID): Flow<MediaStreamTrack> = groupSfu.observeRemoteTracks(callId)
    fun hasGroupSfuSession(callId: UUID): Boolean = groupSfu.hasSession(callId)
    fun groupRemoteVideoTrackIds(callId: UUID): List<String> = groupSfu.remoteVideoTrackIds(callId)

    init {
        runCatching {
            connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasUnavailable = lastAvailableNetwork == null
                    val changed = lastAvailableNetwork != null && lastAvailableNetwork != network
                    lastAvailableNetwork = network
                    if (changed || wasUnavailable) scope.launch { restartActiveCalls() }
                }

                override fun onLost(network: Network) {
                    if (connectivityManager.activeNetwork == null) {
                        lastAvailableNetwork = null
                        scope.launch {
                            activeCallSnapshot().forEach { callId ->
                                runCatching { calls.reportConnectionState(callId, CallConnectionState.DISCONNECTED) }
                            }
                        }
                    }
                }
            })
        }
    }

    suspend fun startOutgoing(
        conversationId: UUID,
        type: CallType,
        inviteeUserIds: List<UUID> = emptyList()
    ): Call {
        check(media.requestMediaAccess(type)) {
            if (type == CallType.VIDEO) "Microphone and camera permissions are required."
            else "Microphone permission is required."
        }
        val call = calls.startCall(conversationId, type, inviteeUserIds, UUID.randomUUID())
        setupCall(call, incoming = false)
        return call
    }

    suspend fun acceptIncoming(callId: UUID) {
        check(setupCallExists(callId).not()) { "This call is already being prepared." }
        val call = calls.getCall(callId) ?: error("Call invitation is no longer available.")
        check(call.state == CallState.RINGING && call.expiresAt?.isAfter(java.time.Instant.now()) == true) {
            "Call invitation has expired."
        }
        check(media.requestMediaAccess(call.type)) {
            if (call.type == CallType.VIDEO) "Microphone and camera permissions are required."
            else "Microphone permission is required."
        }
        // Subscribe to private signaling before accepting so the caller's SDP offer is not lost.
        setupCall(call, incoming = true, acceptAfterSetup = true)
    }

    suspend fun rejectIncoming(callId: UUID) {
        calls.rejectCall(callId, CallEndReason.DECLINED)
        notifications.cancelCallNotification(callId)
    }

    suspend fun cancelOutgoing(callId: UUID) {
        calls.cancelCall(callId)
        releaseLocalResources(callId)
        notifications.cancelCallNotification(callId)
    }

    suspend fun endCall(callId: UUID) {
        calls.endCall(callId, CallEndReason.HANGUP)
        releaseLocalResources(callId)
        notifications.cancelCallNotification(callId)
    }

    suspend fun setMicrophoneEnabled(callId: UUID, enabled: Boolean) {
        if (groupSfu.hasSession(callId)) groupSfu.setMicrophoneEnabled(callId, enabled)
        else media.setMicrophoneEnabled(callId, enabled)
        preferredMicrophoneState[callId] = enabled
        val local = localParticipant(callId)
        calls.updateLocalMediaState(callId, audioEnabled = enabled, videoEnabled = local.videoEnabled)
    }

    suspend fun setCameraEnabled(callId: UUID, enabled: Boolean) {
        if (groupSfu.hasSession(callId)) groupSfu.setCameraEnabled(callId, enabled)
        else media.setCameraEnabled(callId, enabled)
        val local = localParticipant(callId)
        calls.updateLocalMediaState(callId, audioEnabled = local.audioEnabled, videoEnabled = enabled)
    }

    suspend fun switchCamera(callId: UUID) {
        if (groupSfu.hasSession(callId)) groupSfu.switchCamera(callId)
        else media.switchCamera(callId)
    }
    suspend fun selectAudioRoute(routeId: String) = audioRoutes.selectRoute(routeId)

    private suspend fun setupCall(
        call: Call,
        incoming: Boolean,
        acceptAfterSetup: Boolean = false
    ) {
        setupMutex.withLock {
            check(activeCallIds.isEmpty()) { "Another call is already active on this device." }
            check(activeCallIds.add(call.id)) { "Call media is already initialized." }
        }
        try {
            audioRoutes.startCallAudio()
            // Metered SFU session creation requires an accepted group participant.
            // Direct calls still subscribe to signaling before accepting to avoid losing the caller's SDP.
            if (acceptAfterSetup && call.scope == CallScope.GROUP) calls.acceptCall(call.id)
            val servers = iceServers.getIceServers(call.id)
            if (call.scope == CallScope.GROUP) {
                groupSfu.start(call.id, call.type, servers)
            } else {
                webRtc.createSession(call.id, call.type, servers)
            }
            if (acceptAfterSetup && call.scope == CallScope.DIRECT) calls.acceptCall(call.id)
            CallForegroundService.start(context, call.id, call.type == CallType.VIDEO, cameraActive = call.type == CallType.VIDEO && media.hasCameraPermission())

            val callJob = scope.launch {
                var offerCreated = false
                calls.observeCall(call.id).collect { remote ->
                    if (remote == null) return@collect
                    if (call.scope == CallScope.DIRECT && remote.state == CallState.CONNECTING && !offerCreated && !incoming) {
                        offerCreated = true
                        webRtc.createOffer(call.id)
                    }
                    if (remote.state == CallState.CONNECTED) {
                        runCatching { telecom.setActive(call.id) }
                    }
                    if (CallStateTerminal.isTerminal(remote.state)) {
                        releaseLocalResources(call.id)
                    }
                }
            }
            val rtcJob = scope.launch {
                webRtc.observeEvents(call.id).collect { event ->
                    when (event) {
                        WebRtcEvent.Connected -> calls.reportConnectionState(call.id, CallConnectionState.CONNECTED)
                        WebRtcEvent.Reconnecting -> calls.reportConnectionState(call.id, CallConnectionState.DISCONNECTED)
                        is WebRtcEvent.Failed -> {
                            runCatching { calls.reportConnectionState(call.id, CallConnectionState.FAILED) }
                            runCatching { calls.endCall(call.id, CallEndReason.NETWORK) }
                            releaseLocalResources(call.id)
                        }
                        WebRtcEvent.VideoUnavailable -> {
                            val local = runCatching { localParticipant(call.id) }.getOrNull()
                            if (local != null) calls.updateLocalMediaState(call.id, local.audioEnabled, false)
                        }
                        else -> Unit
                    }
                }
            }
            val groupConnectionJob = if (call.scope == CallScope.GROUP) {
                scope.launch {
                    groupSfu.observeConnectionStates(call.id).collect { state ->
                        if (state !in setOf(CallConnectionState.NEW, CallConnectionState.CLOSED)) {
                            runCatching { calls.reportConnectionState(call.id, state) }
                        }
                        if (state == CallConnectionState.FAILED) {
                            runCatching { calls.endCall(call.id, CallEndReason.NETWORK) }
                            releaseLocalResources(call.id)
                        }
                    }
                }
            } else null
            val groupSubscriptionJob = if (call.scope == CallScope.GROUP) {
                scope.launch {
                    while (setupCallExists(call.id)) {
                        runCatching { groupSfu.refreshSubscriptions(call.id) }
                        kotlinx.coroutines.delay(2_500L)
                    }
                }
            } else null
            observerJobs[call.id] = listOfNotNull(callJob, rtcJob, groupConnectionJob, groupSubscriptionJob)

            runCatching {
                telecom.registerCall(
                    callId = call.id,
                    displayName = "TapChat contact",
                    type = call.type,
                    incoming = incoming,
                    onAnswer = { /* The in-app call action owns acceptance and permission checks. */ },
                    onDisconnect = { runCatching { endCall(call.id) } },
                    onSetActive = {
                        runCatching {
                            val enabled = preferredMicrophoneState[call.id] ?: true
                            if (groupSfu.hasSession(call.id)) groupSfu.setMicrophoneEnabled(call.id, enabled)
                            else media.setMicrophoneEnabled(call.id, enabled)
                        }
                    },
                    onSetInactive = {
                        runCatching {
                            if (groupSfu.hasSession(call.id)) groupSfu.setMicrophoneEnabled(call.id, false)
                            else media.setMicrophoneEnabled(call.id, false)
                        }
                    }
                )
            }
        } catch (error: Exception) {
            releaseLocalResources(call.id)
            runCatching {
                if (incoming) calls.rejectCall(call.id, CallEndReason.NETWORK)
                else calls.cancelCall(call.id)
            }
            throw error
        }
    }

    private suspend fun localParticipant(callId: UUID) = run {
        val userId = supabaseProvider.client?.auth?.currentSessionOrNull()?.user?.id
            ?.let(UUID::fromString) ?: error("Authentication is required for call media controls.")
        calls.getParticipants(callId).firstOrNull { it.userId == userId }
            ?: error("Current account is not an active call participant.")
    }

    private suspend fun restartActiveCalls() {
        activeCallSnapshot().forEach { callId ->
            if (restartJobs[callId]?.isActive != true) {
                restartJobs[callId] = scope.launch {
                    var recovered = false
                    RESTART_DELAYS_MS.forEach { delayMs ->
                        kotlinx.coroutines.delay(delayMs)
                        if (connectivityManager.activeNetwork == null) return@forEach
                        val result = runCatching {
                            if (groupSfu.hasSession(callId)) groupSfu.restartIce(callId)
                            else webRtc.restartIce(callId)
                        }
                        if (result.isSuccess) {
                            recovered = true
                            return@launch
                        }
                    }
                    if (!recovered && callId in activeCallSnapshot()) {
                        runCatching { calls.endCall(callId, CallEndReason.NETWORK) }
                        releaseLocalResources(callId)
                    }
                }
            }
        }
    }

    private suspend fun activeCallSnapshot(): List<UUID> =
        setupMutex.withLock { activeCallIds.toList() }

    private suspend fun setupCallExists(callId: UUID): Boolean =
        setupMutex.withLock { callId in activeCallIds }

    private suspend fun releaseLocalResources(callId: UUID) {
        val wasActive = setupMutex.withLock { activeCallIds.remove(callId) }
        if (!wasActive) return
        restartJobs.remove(callId)?.cancel()
        preferredMicrophoneState.remove(callId)
        observerJobs.remove(callId)?.forEach { it.cancel() }
        runCatching { webRtc.closeSession(callId) }
        runCatching { groupSfu.close(callId) }
        runCatching { audioRoutes.stopCallAudio() }
        runCatching { telecom.disconnect(callId) }
        runCatching { CallForegroundService.stop(context) }
    }
}

private val RESTART_DELAYS_MS = longArrayOf(1_000L, 2_000L, 4_000L)

private object CallStateTerminal {
    fun isTerminal(state: CallState) = state in setOf(
        CallState.ENDED, CallState.REJECTED, CallState.MISSED,
        CallState.FAILED, CallState.CANCELLED
    )
}
