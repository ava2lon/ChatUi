package com.ava2lon.tapchat.data.remote
import java.util.UUID
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
enum class RealtimeConnectionState { DISCONNECTED, CONNECTING, CONNECTED, FAILED }
data class RealtimeInvalidation(val table: String, val action: String, val committedAt: String)
interface RealtimeSubscriptionManager {
    val connectionState: StateFlow<RealtimeConnectionState>
    val invalidations: SharedFlow<RealtimeInvalidation>
    suspend fun start(userId: UUID)
    suspend fun stop()
}
