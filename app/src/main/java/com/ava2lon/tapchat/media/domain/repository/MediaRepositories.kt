package com.ava2lon.tapchat.media.domain.repository

import com.ava2lon.tapchat.media.domain.model.MediaAttachment
import com.ava2lon.tapchat.media.domain.model.MediaDownloadPreferences
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.model.ProcessedMedia
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

interface MediaRepository {
    fun observeAttachments(messageId: UUID): Flow<List<MediaAttachment>>
    suspend fun getAttachmentsForMessage(messageId: UUID): List<MediaAttachment>
    fun observeConversationAttachments(conversationId: UUID): Flow<Map<UUID, List<MediaAttachment>>>
    suspend fun syncAttachments(messageIds: List<UUID>)
    suspend fun stageAttachment(
        conversationId: UUID,
        messageId: UUID,
        selection: MediaSelection
    ): MediaAttachment
    suspend fun markAttachmentSent(attachmentId: UUID, storagePath: String)
    suspend fun markAttachmentAvailable(attachmentId: UUID, accountId: UUID, localPath: String, thumbnailLocalPath: String? = null)
    suspend fun markAttachmentFailed(attachmentId: UUID, reason: String?)
    suspend fun removeUnsentAttachment(attachmentId: UUID)
}

interface MediaUploadRepository {
    fun observeProgress(attachmentId: UUID): Flow<MediaTransferProgress>
    suspend fun enqueue(attachmentId: UUID)
    suspend fun cancel(attachmentId: UUID)
    suspend fun cancelMessage(messageId: UUID)
}

interface MediaDownloadRepository {
    fun download(attachmentId: UUID): Flow<MediaTransferProgress>
    suspend fun enqueue(attachmentId: UUID, manual: Boolean = true)
    suspend fun cancel(attachmentId: UUID)
    suspend fun updatePreferences(preferences: MediaDownloadPreferences)
    fun observePreferences(): Flow<MediaDownloadPreferences>
}

data class PlaybackState(
    val attachmentId: UUID? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val error: String? = null
)

interface MediaPlaybackRepository {
    val player: Player
    val state: StateFlow<PlaybackState>
    suspend fun play(attachmentId: UUID, localPath: String)
    suspend fun pause()
    suspend fun seekTo(positionMs: Long)
    suspend fun setSpeed(speed: Float)
    suspend fun stop()
}

data class VoiceRecordingState(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0L,
    val outputPath: String? = null,
    val waveform: List<Float> = emptyList(),
    val error: String? = null
)

interface VoiceRecordingRepository {
    val state: StateFlow<VoiceRecordingState>
    suspend fun start(outputPath: String)
    suspend fun finish(): String
    suspend fun cancel()
}

interface MediaProcessingRepository {
    suspend fun inspect(selection: MediaSelection): ProcessedMedia
    suspend fun processImage(
        selection: MediaSelection,
        outputPath: String,
        maxDimensionPx: Int,
        quality: Int
    ): ProcessedMedia
    suspend fun createVideoThumbnail(sourcePath: String, outputPath: String): String?
    suspend fun sha256(sourcePath: String): String
}
