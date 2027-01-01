package com.ava2lon.tapchat.feature.chats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.media3.common.Player
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.remote.SupabaseConversationRealtimeDataSource
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.calling.domain.session.CallSessionCoordinator
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.media.data.download.MediaCacheManager
import com.ava2lon.tapchat.media.data.download.MediaShareFileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import com.ava2lon.tapchat.media.domain.repository.MediaUploadRepository
import com.ava2lon.tapchat.media.domain.repository.MediaDownloadRepository
import com.ava2lon.tapchat.media.domain.repository.MediaPlaybackRepository
import com.ava2lon.tapchat.media.domain.repository.VoiceRecordingRepository
import com.ava2lon.tapchat.media.domain.model.MediaAttachment
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MessageRepository,
    private val conversationRepository: ConversationRepository,
    private val authRepository: AuthRepository,
    private val realtime: SupabaseConversationRealtimeDataSource,
    private val mediaRepository: MediaRepository,
    private val mediaUploadRepository: MediaUploadRepository,
    private val mediaDownloadRepository: MediaDownloadRepository,
    private val mediaPlaybackRepository: MediaPlaybackRepository,
    private val voiceRecordingRepository: VoiceRecordingRepository,
    private val mediaCacheManager: MediaCacheManager,
    private val mediaShareFileManager: MediaShareFileManager,
    private val callSessionCoordinator: CallSessionCoordinator,
    @ApplicationContext private val appContext: Context
) : ViewModel() {
    val mediaPlayer: Player get() = mediaPlaybackRepository.player
    private val conversationId = savedStateHandle.get<String>("conversationId").orEmpty()
    private val draft = MutableStateFlow("")
    private val sending = MutableStateFlow(false)
    private val loadingOlder = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private val activeCallId = MutableStateFlow<String?>(null)
    private val callError = MutableStateFlow<String?>(null)
    private val selectedMedia = MutableStateFlow<List<MediaSelection>>(emptyList())
    private val downloadProgress = MutableStateFlow<Map<UUID, com.ava2lon.tapchat.media.domain.model.MediaTransferProgress>>(emptyMap())
    private val conversationAttachments = runCatching { mediaRepository.observeConversationAttachments(UUID.fromString(conversationId)) }.getOrElse { kotlinx.coroutines.flow.flowOf(emptyMap()) }
    private val otherUserTyping = MutableStateFlow(false)
    private val otherUserOnline = MutableStateFlow(false)
    private val isGroup = MutableStateFlow(false)
    private val accessAllowed = MutableStateFlow(false)
    private val reactions = MutableStateFlow<Map<UUID, com.ava2lon.tapchat.domain.model.MessageReactionSummary>>(emptyMap())
    private var voiceStartJob: Job? = null
    private var typingStopJob: Job? = null
    private var typingExpiryJob: Job? = null
    private var typingActive = false
    private val messages = repository.getMessages(conversationId)

    init {
        // Keep an open chat bound to the currently authenticated account and the
        // server-authoritative active-membership list. A lost session or membership
        // revocation closes the UI gate and clears transient plaintext immediately.
        viewModelScope.launch {
            authRepository.observeSession().collectLatest { session ->
                accessAllowed.value = false
                clearSensitiveChatState()
                val signedIn = session as? AuthSessionState.SignedIn ?: return@collectLatest
                val accountId = runCatching { UUID.fromString(signedIn.userId) }.getOrNull()
                    ?: return@collectLatest
                while (true) {
                    val activeConversation = runCatching {
                        conversationRepository.getConversation(conversationId).first()
                    }.getOrNull()
                    if (activeConversation == null) {
                        // Fail closed while offline or after revocation, but keep
                        // rechecking so a transient network failure does not strand
                        // an otherwise authorized user behind a permanently closed gate.
                        accessAllowed.value = false
                        clearSensitiveChatState()
                        delay(15_000L)
                        continue
                    }
                    accessAllowed.value = true
                    delay(15_000L)
                }
            }
        }
        viewModelScope.launch {
            messages.collect { items ->
                if (!accessAllowed.value) {
                    reactions.value = emptyMap()
                    return@collect
                }
                runCatching { repository.getReactions(items.map { it.messageId }) }
                    .onSuccess { reactions.value = it }
            }
        }
        viewModelScope.launch {
            conversationRepository.getConversation(conversationId).collect { conversation ->
                isGroup.value = conversation?.isGroup == true
            }
        }
        viewModelScope.launch {
            runCatching {
                repository.syncLatestMessages(conversationId)
                conversationRepository.markAsRead(conversationId)
            }
            runCatching {
                realtime.observe(UUID.fromString(conversationId))
                    .retryWhen { _, attempt ->
                        val exponent = attempt.coerceAtMost(5).toInt()
                        val baseDelay = 1_000L * (1L shl exponent)
                        delay(baseDelay + Random.nextLong(0L, (baseDelay / 4).coerceAtLeast(1L)))
                        true
                    }
                    .collect {
                        runCatching {
                            repository.syncLatestMessages(conversationId)
                            conversationRepository.markAsRead(conversationId)
                        }
                    }
            }
        }
        viewModelScope.launch {
            runCatching {
                realtime.observeTyping(UUID.fromString(conversationId))
                    .retryWhen { _, attempt ->
                        val exponent = attempt.coerceAtMost(5).toInt()
                        val baseDelay = 1_000L * (1L shl exponent)
                        delay(baseDelay + Random.nextLong(0L, (baseDelay / 4).coerceAtLeast(1L)))
                        true
                    }
                    .collect { event ->
                        typingExpiryJob?.cancel()
                        otherUserTyping.value = event.isTyping
                        if (event.isTyping) {
                            typingExpiryJob = viewModelScope.launch {
                                delay(4_000)
                                otherUserTyping.value = false
                            }
                        }
                    }
            }
        }
        viewModelScope.launch {
            runCatching {
                realtime.observePresence(UUID.fromString(conversationId))
                    .retryWhen { _, attempt ->
                        val exponent = attempt.coerceAtMost(5).toInt()
                        val baseDelay = 1_000L * (1L shl exponent)
                        delay(baseDelay + Random.nextLong(0L, (baseDelay / 4).coerceAtLeast(1L)))
                        true
                    }
                    .collect { online -> otherUserOnline.value = online }
            }.onFailure {
                otherUserOnline.value = false
            }
        }
    }

    private val messagesWithReactions = combine(messages, reactions) { items, reactionCounts -> items to reactionCounts }

    private val coreUiState = combine(messagesWithReactions, draft, sending, error, loadingOlder) {
            messageData, text, isSending, messageError, isLoadingOlder ->
        ChatScreenUiState(
            conversationId = conversationId,
            messages = messageData.first,
            draft = text,
            isSending = isSending,
            error = messageError,
            isLoadingOlder = isLoadingOlder,
            reactions = messageData.second
        )
    }

    private val mediaUiState = combine(coreUiState, selectedMedia, conversationAttachments, downloadProgress, mediaPlaybackRepository.state) { state, media, attachments, progress, playback ->
        state.copy(selectedMedia = media, attachments = attachments, downloadProgress = progress, playback = playback)
    }

    private val recordingUiState = combine(mediaUiState, voiceRecordingRepository.state) { state, recording ->
        state.copy(voiceRecording = recording)
    }

    private val typingUiState = combine(recordingUiState, otherUserTyping) { state, isTyping ->
        state.copy(isOtherUserTyping = isTyping)
    }

    private val presenceUiState = combine(typingUiState, otherUserOnline) { state, isOnline ->
        state.copy(isOtherUserOnline = isOnline)
    }

    val uiState = combine(presenceUiState, isGroup, activeCallId, callError, accessAllowed) { state, group, callId, callMessage, allowed ->
        if (!allowed) ChatScreenUiState(conversationId)
        else state.copy(isGroup = group, activeCallId = callId, callError = callMessage)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ChatScreenUiState(conversationId)
    )

    private fun clearSensitiveChatState() {
        val callIdToEnd = activeCallId.value?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        draft.value = ""
        sending.value = false
        loadingOlder.value = false
        error.value = null
        selectedMedia.value = emptyList()
        downloadProgress.value = emptyMap()
        reactions.value = emptyMap()
        otherUserTyping.value = false
        otherUserOnline.value = false
        activeCallId.value = null
        callError.value = null
        typingExpiryJob?.cancel()
        typingExpiryJob = null
        typingStopJob?.cancel()
        typingStopJob = null
        typingActive = false
        voiceStartJob?.cancel()
        voiceStartJob = null
        viewModelScope.launch {
            runCatching { mediaPlaybackRepository.stop() }
            runCatching { voiceRecordingRepository.cancel() }
            callIdToEnd?.let { runCatching { callSessionCoordinator.endCall(it) } }
        }
    }

    fun startCall(type: CallType) {
        if (!accessAllowed.value) return
        if (isGroup.value) {
            callError.value = "Group calls are not enabled until the LiveKit SFU is configured and verified."
            return
        }
        viewModelScope.launch {
            callError.value = null
            runCatching {
                callSessionCoordinator.startOutgoing(UUID.fromString(conversationId), type)
            }.onSuccess { call ->
                activeCallId.value = call.id.toString()
            }.onFailure { failure ->
                callError.value = failure.message ?: "Call could not be started."
            }
        }
    }

    fun clearActiveCall() {
        activeCallId.value = null
    }

    fun loadOlderMessages() {
        if (!accessAllowed.value) return
        val oldest = uiState.value.messages.firstOrNull() ?: return
        if (loadingOlder.value) return
        viewModelScope.launch {
            loadingOlder.value = true
            try {
                repository.loadOlderMessages(conversationId, oldest.createdAt, oldest.messageId, 50)
            } catch (exception: Exception) {
                error.value = exception.message ?: "Older messages could not be loaded."
            } finally {
                loadingOlder.value = false
            }
        }
    }

    fun onDraftChanged(value: String) {
        if (!accessAllowed.value) return
        draft.value = value
        error.value = null
        if (value.isBlank()) {
            stopTyping()
        } else {
            if (!typingActive) {
                typingActive = true
                viewModelScope.launch {
                    runCatching {
                        realtime.setTypingStatus(UUID.fromString(conversationId), true)
                    }
                }
            }
            typingStopJob?.cancel()
            typingStopJob = viewModelScope.launch {
                delay(2_500)
                stopTyping()
            }
        }
    }

    private fun stopTyping() {
        typingStopJob?.cancel()
        typingStopJob = null
        if (!typingActive) return
        typingActive = false
        viewModelScope.launch {
            runCatching {
                realtime.setTypingStatus(UUID.fromString(conversationId), false)
            }
        }
    }

    fun editMessage(messageId: UUID, body: String) {
        if (!accessAllowed.value) return
        viewModelScope.launch {
            runCatching { repository.editMessage(messageId, body) }
                .onFailure { error.value = it.message ?: "Message could not be edited." }
        }
    }

    fun deleteMessageForEveryone(messageId: UUID) {
        if (!accessAllowed.value) return
        viewModelScope.launch {
            runCatching {
                val attachments = mediaRepository.getAttachmentsForMessage(messageId)
                mediaUploadRepository.cancelMessage(messageId)
                cancelMessageDownloads(attachments)
                repository.deleteMessageForEveryone(messageId)
                cleanupDeletedMessageMedia(attachments)
            }.onFailure { error.value = it.message ?: "Message could not be deleted." }
        }
    }

    fun deleteMessageForMe(messageId: UUID) {
        if (!accessAllowed.value) return
        viewModelScope.launch {
            runCatching {
                val attachments = mediaRepository.getAttachmentsForMessage(messageId)
                mediaUploadRepository.cancelMessage(messageId)
                cancelMessageDownloads(attachments)
                repository.deleteMessageForMe(messageId)
                cleanupDeletedMessageMedia(attachments)
            }.onFailure { error.value = it.message ?: "Message could not be deleted." }
        }
    }

    private suspend fun cancelMessageDownloads(attachments: List<MediaAttachment>) {
        attachments.forEach { attachment ->
            runCatching { mediaDownloadRepository.cancel(attachment.id) }
        }
    }

    private suspend fun cleanupDeletedMessageMedia(attachments: List<MediaAttachment>) {
        attachments.forEach { attachment ->
            mediaCacheManager.removeAttachmentFiles(attachment)
        }
    }

    fun reactToMessage(messageId: UUID, reaction: String) {
        if (!accessAllowed.value) return
        viewModelScope.launch {
            val isMine = reaction in reactions.value[messageId]?.mine.orEmpty()
            runCatching {
                if (isMine) repository.removeReaction(messageId, reaction)
                else repository.setReaction(messageId, reaction)
            }.onSuccess {
                reactions.value = repository.getReactions(uiState.value.messages.map { it.messageId })
            }.onFailure { error.value = it.message ?: "Reaction could not be updated." }
        }
    }

    fun startVoiceRecording() {
        if (!accessAllowed.value) return
        if (sending.value || selectedMedia.value.isNotEmpty() || voiceStartJob?.isActive == true) return
        val path = File(appContext.filesDir, "media/staging/voice-" + UUID.randomUUID() + ".m4a").absolutePath
        voiceStartJob = viewModelScope.launch {
            runCatching { voiceRecordingRepository.start(path) }
                .onFailure { error.value = it.message ?: "Microphone recording could not start." }
        }
    }

    fun finishVoiceRecording() {
        if (!accessAllowed.value) return
        if (sending.value) return
        sending.value = true
        viewModelScope.launch {
            var path: String? = null
            var messageCreated = false
            val messageId = UUID.randomUUID()
            try {
                voiceStartJob?.join()
                check(voiceRecordingRepository.state.value.isRecording) {
                    voiceRecordingRepository.state.value.error ?: "Voice recording did not start."
                }
                val completedPath = voiceRecordingRepository.finish()
                path = completedPath
                val file = File(completedPath)
                val selection = MediaSelection(
                    sourceUri = Uri.fromFile(file).toString(),
                    displayName = file.name,
                    declaredMimeType = "audio/mp4",
                    sizeBytes = file.length(),
                    requestedType = AttachmentType.VOICE,
                    waveform = voiceRecordingRepository.state.value.waveform
                )
                repository.createPendingMediaMessage(conversationId, draft.value, "voice", messageId)
                messageCreated = true
                val attachment = mediaRepository.stageAttachment(UUID.fromString(conversationId), messageId, selection)
                mediaUploadRepository.enqueue(attachment.id)
                file.delete()
                voiceRecordingRepository.cancel()
                draft.value = ""
            } catch (failure: Exception) {
                path?.let { File(it).delete() }
                runCatching { voiceRecordingRepository.cancel() }
                if (messageCreated) runCatching { repository.updateMediaMessageStatus(messageId, "Failed") }
                error.value = failure.message ?: "Unable to send the voice message."
            } finally {
                sending.value = false
            }
        }
    }

    fun cancelVoiceRecording() {
        voiceStartJob?.cancel()
        voiceStartJob = null
        viewModelScope.launch { voiceRecordingRepository.cancel() }
    }
    fun createAttachmentShareCopy(attachment: MediaAttachment, onReady: (File) -> Unit) {
        if (!accessAllowed.value) return
        val path = attachment.localPath ?: run { error.value = "Download the attachment before opening it."; return }
        viewModelScope.launch {
            runCatching { mediaShareFileManager.createShareCopy(path, attachment.originalFilename) }
                .onSuccess(onReady)
                .onFailure { error.value = it.message ?: "Attachment could not be prepared for sharing." }
        }
    }

    fun acquireMediaLease(attachmentId: UUID) = mediaCacheManager.acquire(attachmentId)
    fun releaseMediaLease(attachmentId: UUID) = mediaCacheManager.release(attachmentId)

    fun playAttachment(attachment: MediaAttachment) {
        if (!accessAllowed.value) return
        val path = attachment.localPath ?: return
        viewModelScope.launch { runCatching { mediaPlaybackRepository.play(attachment.id, path) }.onFailure { error.value = it.message } }
    }

    fun pausePlayback() { viewModelScope.launch { mediaPlaybackRepository.pause() } }
    fun seekPlayback(positionMs: Long) { viewModelScope.launch { mediaPlaybackRepository.seekTo(positionMs) } }
    fun setPlaybackSpeed(speed: Float) { viewModelScope.launch { mediaPlaybackRepository.setSpeed(speed) } }

    fun downloadAttachment(attachmentId: UUID) {
        if (!accessAllowed.value) return
        viewModelScope.launch {
            mediaDownloadRepository.download(attachmentId).collect { progress ->
                downloadProgress.value = downloadProgress.value + (attachmentId to progress)
            }
        }
    }

    fun onMediaPickerError(message: String) { error.value = message }

    fun onMediaSelected(items: List<MediaSelection>) {
        if (!accessAllowed.value) return
        if (items.isEmpty()) return
        val combined = (selectedMedia.value + items).distinctBy { it.sourceUri }
        if (combined.size > 10) { error.value = "You can attach up to 10 files to one message."; return }
        val types = combined.mapNotNull { attachmentType(it.declaredMimeType) }.distinct()
        if (types.size != 1 || combined.any { attachmentType(it.declaredMimeType) == null }) {
            error.value = "Send one media category per message. Select images, video, audio or documents separately."
            return
        }
        selectedMedia.value = combined
        error.value = null
    }

    fun removeSelectedMedia(sourceUri: String) {
        selectedMedia.value = selectedMedia.value.filterNot { it.sourceUri == sourceUri }
    }

    fun sendMedia() {
        if (!accessAllowed.value) return
        val selected = selectedMedia.value
        if (selected.isEmpty() || sending.value) return
        val type = attachmentType(selected.first().declaredMimeType) ?: run { error.value = "Unsupported attachment type."; return }
        sending.value = true
        viewModelScope.launch {
            error.value = null
            val messageId = UUID.randomUUID()
            val staged = mutableListOf<com.ava2lon.tapchat.media.domain.model.MediaAttachment>()
            try {
                repository.createPendingMediaMessage(conversationId, draft.value, type.name.lowercase(), messageId)
                selected.forEach { staged += mediaRepository.stageAttachment(UUID.fromString(conversationId), messageId, it) }
                mediaUploadRepository.enqueue(staged.first().id)
                selectedMedia.value = emptyList()
                draft.value = ""
            } catch (failure: Exception) {
                staged.forEach { attachment -> runCatching { mediaRepository.removeUnsentAttachment(attachment.id) } }
                runCatching { repository.updateMediaMessageStatus(messageId, "Failed") }
                error.value = failure.message ?: "Unable to prepare the media message."
            } finally { sending.value = false }
        }
    }

    private fun attachmentType(mimeType: String?): AttachmentType? = when {
        mimeType == null -> null
        mimeType.startsWith("image/") -> AttachmentType.IMAGE
        mimeType.startsWith("video/") -> AttachmentType.VIDEO
        mimeType.startsWith("audio/") -> AttachmentType.AUDIO
        mimeType.startsWith("application/") -> AttachmentType.DOCUMENT
        mimeType.startsWith("text/") -> AttachmentType.DOCUMENT
        else -> null
    }
    fun send() {
        if (!accessAllowed.value) return
        val body = draft.value.trim()
        if (body.isEmpty() || sending.value) return
        sending.value = true
        viewModelScope.launch {
            stopTyping()
            error.value = null
            try {
                repository.sendMessage(conversationId, body)
                draft.value = ""
            } catch (exception: Exception) {
                error.value = exception.message ?: "Message could not be sent."
            } finally {
                sending.value = false
            }
        }
    }
}
