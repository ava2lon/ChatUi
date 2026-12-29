package com.ava2lon.tapchat.data.remote
import com.ava2lon.tapchat.di.ApplicationScope
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.realtime.postgresChangeFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Singleton
class SupabaseRealtimeManager @Inject constructor(
    private val clientProvider: SupabaseClientProvider,
    @ApplicationScope private val scope: CoroutineScope
) : RealtimeSubscriptionManager {
    private val mutex = Mutex()
    private var channel: RealtimeChannel? = null
    private var activeUserId: UUID? = null
    private val jobs = mutableListOf<Job>()
    private val seenEvents = LinkedHashSet<String>()
    private val mutableConnectionState = MutableStateFlow(RealtimeConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<RealtimeConnectionState> = mutableConnectionState.asStateFlow()
    private val mutableInvalidations = MutableSharedFlow<RealtimeInvalidation>(
        replay = 0, extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val invalidations: SharedFlow<RealtimeInvalidation> = mutableInvalidations.asSharedFlow()

    override suspend fun start(userId: UUID) {
        mutex.withLock {
        if (activeUserId == userId && channel != null) return@withLock
        stopLocked()
        val client = clientProvider.client ?: throw BackendUnavailableException()
        val next = client.realtime.channel("tapchat:user:$userId")
        channel = next
        activeUserId = userId
        mutableConnectionState.value = RealtimeConnectionState.CONNECTING
        jobs += scope.launch {
            next.status.collect { status ->
                mutableConnectionState.value = when (status) {
                    RealtimeChannel.Status.SUBSCRIBED -> RealtimeConnectionState.CONNECTED
                    RealtimeChannel.Status.SUBSCRIBING -> RealtimeConnectionState.CONNECTING
                    else -> RealtimeConnectionState.DISCONNECTED
                }
            }
        }
        jobs += scope.launch {
            next.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "user_settings"
                filter { eq("user_id", userId.toString()) }
            }.collect { action -> emitInvalidation(action) }
        }
        try {
            // The SDK owns reconnect/rejoin and refreshes the channel auth token.
            next.subscribe(blockUntilSubscribed = false)
        } catch (error: Exception) {
            mutableConnectionState.value = RealtimeConnectionState.FAILED
            throw error
        }
        }
    }

    override suspend fun stop() = mutex.withLock { stopLocked() }

    private suspend fun stopLocked() {
        jobs.forEach(Job::cancel)
        jobs.clear()
        val old = channel
        channel = null
        activeUserId = null
        if (old != null) runCatching { old.realtime.removeChannel(old) }
        mutableConnectionState.value = RealtimeConnectionState.DISCONNECTED
    }

    private fun emitInvalidation(action: PostgresAction) {
        val record = when (action) {
            is PostgresAction.Insert -> action.record
            is PostgresAction.Update -> action.record
            is PostgresAction.Delete -> action.oldRecord
            is PostgresAction.Select -> action.record
        }
        val actionName = when (action) {
            is PostgresAction.Insert -> "INSERT"
            is PostgresAction.Update -> "UPDATE"
            is PostgresAction.Delete -> "DELETE"
            is PostgresAction.Select -> "SELECT"
        }
        val rowId = record["user_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val key = "${action.commitTimestamp}:$rowId:$actionName"
        val isNew = synchronized(seenEvents) {
            if (!seenEvents.add(key)) false else {
                if (seenEvents.size > 512) seenEvents.remove(seenEvents.first())
                true
            }
        }
        if (isNew) mutableInvalidations.tryEmit(
            RealtimeInvalidation("user_settings", actionName, action.commitTimestamp.toString())
        )
    }
}
