package com.ava2lon.tapchat.media.data.playback

import android.content.Context
import android.net.Uri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ava2lon.tapchat.media.data.download.MediaCacheManager
import com.ava2lon.tapchat.media.data.remote.MediaRemoteDataSource
import com.ava2lon.tapchat.media.domain.repository.MediaPlaybackRepository
import com.ava2lon.tapchat.media.domain.repository.PlaybackState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

@Singleton
class MediaPlaybackRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cacheManager: MediaCacheManager,
    private val remote: MediaRemoteDataSource
) : MediaPlaybackRepository, DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(PlaybackState())
    private var progressJob: Job? = null
    private var leasedAttachmentId: UUID? = null
    private var playbackAccountId: UUID? = null
    private val exoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true
        )
        setHandleAudioBecomingNoisy(true)
        val mediaPlayer = this
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                mutableState.update { it.copy(isPlaying = isPlaying, positionMs = mediaPlayer.currentPosition.coerceAtLeast(0L), durationMs = mediaPlayer.duration.coerceAtLeast(0L)) }
                if (isPlaying) startProgressUpdates() else progressJob?.cancel()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                mutableState.update {
                    it.copy(
                        positionMs = mediaPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = mediaPlayer.duration.coerceAtLeast(0L),
                        isPlaying = mediaPlayer.isPlaying
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    mutableState.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    progressJob?.cancel()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                mutableState.update { it.copy(isPlaying = false, error = error.message ?: "Media playback failed.") }
                releaseCurrentLease()
            }
        })
    }

    override val player: Player get() = exoPlayer
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override suspend fun play(attachmentId: UUID, localPath: String) = withContext(Dispatchers.Main.immediate) {
        val accountId = remote.currentUserId()
            ?: throw IllegalStateException("Sign in again to play downloaded media.")
        val file = File(localPath).canonicalFile
        val cacheRoot = File(File(context.filesDir, "media/cache"), accountId.toString()).canonicalFile
        require(file.isFile && file.length() > 0L && file.canonicalPath.startsWith(cacheRoot.canonicalPath + File.separator)) {
            "Media file does not belong to the active account cache."
        }
        val alreadyLoaded = mutableState.value.attachmentId == attachmentId && playbackAccountId == accountId && exoPlayer.mediaItemCount > 0
        if (!alreadyLoaded) cacheManager.acquire(attachmentId)
        if (!file.isFile || file.length() <= 0L) {
            if (!alreadyLoaded) cacheManager.release(attachmentId)
            throw IllegalArgumentException("Downloaded media file is unavailable.")
        }
        if (alreadyLoaded) {
            exoPlayer.play()
        } else {
            progressJob?.cancel()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            releaseCurrentLease()
            leasedAttachmentId = attachmentId
            playbackAccountId = accountId
            mutableState.value = PlaybackState(attachmentId = attachmentId)
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            exoPlayer.prepare()
            exoPlayer.play()
        }
        startProgressUpdates()
    }

    override suspend fun pause() = withContext(Dispatchers.Main.immediate) {
        exoPlayer.pause()
        mutableState.update { it.copy(isPlaying = false, positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)) }
        progressJob?.cancel()
        Unit
    }

    override suspend fun seekTo(positionMs: Long) = withContext(Dispatchers.Main.immediate) {
        exoPlayer.seekTo(positionMs.coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L)))
        mutableState.update { it.copy(positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)) }
    }

    override suspend fun setSpeed(speed: Float) = withContext(Dispatchers.Main.immediate) {
        require(speed in setOf(1f, 1.5f, 2f)) { "Playback speed must be 1.0x, 1.5x or 2.0x." }
        exoPlayer.playbackParameters = PlaybackParameters(speed)
        mutableState.update { it.copy(speed = speed) }
    }

    override suspend fun stop() = withContext(Dispatchers.Main.immediate) {
        progressJob?.cancel()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        releaseCurrentLease()
        mutableState.value = PlaybackState()
    }

    override fun onStop(owner: LifecycleOwner) {
        exoPlayer.pause()
        mutableState.update { it.copy(isPlaying = false, positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)) }
        progressJob?.cancel()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        progressJob?.cancel()
        exoPlayer.release()
        releaseCurrentLease()
        scope.cancel()
    }

    private fun releaseCurrentLease() {
        leasedAttachmentId?.let(cacheManager::release)
        leasedAttachmentId = null
        playbackAccountId = null
    }

    private fun startProgressUpdates() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                if (playbackAccountId == null || remote.currentUserId() != playbackAccountId) {
                    // Do not call stop() here: it cancels this progress job. Release
                    // the player and its cache lease directly on the main dispatcher.
                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()
                    releaseCurrentLease()
                    mutableState.value = PlaybackState()
                    break
                }
                mutableState.update {
                    it.copy(
                        isPlaying = exoPlayer.isPlaying,
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    )
                }
                delay(250)
            }
        }
    }
}
