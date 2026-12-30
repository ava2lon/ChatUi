package com.ava2lon.tapchat.calling.telecom

import android.content.Context
import android.net.Uri
import android.telecom.DisconnectCause
import androidx.core.telecom.CallAttributesCompat
import androidx.core.telecom.CallControlScope
import androidx.core.telecom.CallsManager
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.repository.CallTelecomRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class AndroidCallTelecomRepository @Inject constructor(
    @ApplicationContext context: Context
) : CallTelecomRepository {
    private val manager = CallsManager(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private val controls = java.util.concurrent.ConcurrentHashMap<UUID, CallControlScope>()
    private val jobs = java.util.concurrent.ConcurrentHashMap<UUID, kotlinx.coroutines.Job>()

    init {
        manager.registerAppWithTelecom(
            CallsManager.CAPABILITY_BASELINE or CallsManager.CAPABILITY_SUPPORTS_VIDEO_CALLING
        )
    }

    override suspend fun registerCall(
        callId: UUID,
        displayName: String,
        type: CallType,
        incoming: Boolean,
        onAnswer: suspend (CallType) -> Unit,
        onDisconnect: suspend () -> Unit,
        onSetActive: suspend () -> Unit,
        onSetInactive: suspend () -> Unit
    ) {
        val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
        mutex.withLock {
            check(callId !in jobs) { "Call is already registered with Android Telecom." }
            val job = scope.launch {
                val attributes = CallAttributesCompat(
                    displayName = displayName.ifBlank { "TapChat contact" },
                    address = Uri.parse("tapchat-call:$callId"),
                    direction = if (incoming) CallAttributesCompat.DIRECTION_INCOMING
                        else CallAttributesCompat.DIRECTION_OUTGOING,
                    callType = if (type == CallType.VIDEO) CallAttributesCompat.CALL_TYPE_VIDEO_CALL
                        else CallAttributesCompat.CALL_TYPE_AUDIO_CALL,
                    callCapabilities = CallAttributesCompat.SUPPORTS_SET_INACTIVE
                )
                try {
                    manager.addCall(
                        attributes,
                        onAnswer = { callType ->
                            scope.launch {
                                onAnswer(if (callType == CallAttributesCompat.CALL_TYPE_VIDEO_CALL) CallType.VIDEO else CallType.VOICE)
                            }
                        },
                        onDisconnect = {
                            scope.launch {
                                onDisconnect()
                                mutex.withLock { controls.remove(callId); jobs.remove(callId) }
                            }
                        },
                        onSetActive = { scope.launch { onSetActive() } },
                        onSetInactive = { scope.launch { onSetInactive() } }
                    ) {
                        controls[callId] = this
                        ready.complete(Unit)
                    }
                    controls.remove(callId)
                    jobs.remove(callId)
                } catch (cancelled: CancellationException) {
                    ready.cancel(cancelled)
                    throw cancelled
                } catch (error: Exception) {
                    ready.completeExceptionally(error)
                    mutex.withLock { controls.remove(callId); jobs.remove(callId) }
                }
            }
            jobs[callId] = job
        }
        ready.await()
    }

    override suspend fun setActive(callId: UUID) {
        val control = mutex.withLock { controls[callId] } ?: error("Call is not registered with Android Telecom.")
        control.setActive()
    }

    override suspend fun setInactive(callId: UUID) {
        val control = mutex.withLock { controls[callId] } ?: error("Call is not registered with Android Telecom.")
        control.setInactive()
    }

    override suspend fun disconnect(callId: UUID) {
        val control = mutex.withLock { controls[callId] }
        if (control != null) {
            runCatching { control.disconnect(DisconnectCause(DisconnectCause.LOCAL)) }
        }
        mutex.withLock {
            controls.remove(callId)
            jobs.remove(callId)?.cancel()
        }
    }
}
