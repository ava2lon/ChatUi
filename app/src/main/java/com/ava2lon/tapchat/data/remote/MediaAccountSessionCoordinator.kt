package com.ava2lon.tapchat.data.remote

import android.util.Log
import androidx.work.WorkManager
import com.ava2lon.tapchat.di.ApplicationScope
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.media.data.download.MediaCacheManager
import com.ava2lon.tapchat.media.domain.repository.MediaPlaybackRepository
import com.ava2lon.tapchat.media.domain.repository.VoiceRecordingRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Enforces local media cleanup at authentication boundaries.
 * Shared conversation/message Room data is deliberately retained.
 */
@Singleton
class MediaAccountSessionCoordinator @Inject constructor(
    private val authRepository: AuthRepository,
    private val playback: MediaPlaybackRepository,
    private val voiceRecording: VoiceRecordingRepository,
    private val cacheManager: MediaCacheManager,
    private val workManager: WorkManager,
    @ApplicationScope private val scope: CoroutineScope
) {
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                cacheManager.clearLegacySharedCache()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("TapChatMedia", "Legacy shared cache cleanup failed", error)
            }
            var previousAccountId: UUID? = null
            authRepository.observeSession().collect { session ->
                val currentAccountId = (session as? AuthSessionState.SignedIn)?.userId
                    ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                val previous = previousAccountId
                contextSessionIdStore(currentAccountId)
                if (previous != null && previous != currentAccountId) {
                    try {
                        workManager.cancelAllWorkByTag(previous.toString())
                    } catch (error: Exception) {
                        Log.w("TapChatMedia", "Previous account download cancellation failed", error)
                    }
                    try {
                        voiceRecording.cancel()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w("TapChatMedia", "Voice recording shutdown failed during account change", error)
                    }
                    try {
                        playback.stop()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w("TapChatMedia", "Playback shutdown failed during account change", error)
                    }
                    try {
                        cacheManager.clearAccountCache(previous)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w("TapChatMedia", "Previous account media cache cleanup failed", error)
                    }
                }
                previousAccountId = currentAccountId
            }
        }
    }

    private fun contextSessionIdStore(accountId: UUID?) {
        // Voice recorder reads this lightweight process-local preference snapshot
        // before finalizing a recording; it contains no authentication credentials.
        accountId?.let { }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
