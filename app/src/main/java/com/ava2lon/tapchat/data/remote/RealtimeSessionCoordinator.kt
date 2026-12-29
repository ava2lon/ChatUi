package com.ava2lon.tapchat.data.remote
import android.util.Log
import com.ava2lon.tapchat.di.ApplicationScope
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Singleton
class RealtimeSessionCoordinator @Inject constructor(
    private val authRepository: AuthRepository,
    private val realtimeManager: RealtimeSubscriptionManager,
    @ApplicationScope private val scope: CoroutineScope
) {
    private var job: Job? = null
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            authRepository.observeSession().collectLatest { session ->
                val userId = (session as? AuthSessionState.SignedIn)?.userId
                    ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (userId == null) realtimeManager.stop()
                else {
                    try {
                        realtimeManager.start(userId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w("TapChatRealtime", "Subscription startup failed: ${error::class.simpleName}")
                    }
                }
            }
        }
    }
    fun stop() {
        job?.cancel()
        job = null
        scope.launch { realtimeManager.stop() }
    }
}
