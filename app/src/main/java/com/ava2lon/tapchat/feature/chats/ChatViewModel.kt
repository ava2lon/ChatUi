package com.ava2lon.tapchat.feature.chats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.remote.SupabaseConversationRealtimeDataSource
import com.ava2lon.tapchat.data.sync.MessageSyncScheduler
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.repository.MediaRepository
import com.ava2lon.tapchat.media.domain.repository.MediaUploadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MessageRepository,
    private val conversationRepository: ConversationRepository,
    private val realtime: SupabaseConversationRealtimeDataSource,
    private val syncScheduler: MessageSyncScheduler,
    private val mediaRepository: MediaRepository,
    private val mediaUploadRepository: MediaUploadRepository
) : ViewModel() {
    private val conversationId = savedStateHandle.get<String>("conversationId").orEmpty()
    private val draft = MutableStateFlow("")
    private val sending = MutableStateFlow(false)
    private val loadingOlder = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private val selectedMedia = MutableStateFlow<List<MediaSelection>>(emptyList())
    private val otherUserTyping = MutableStateFlow(false)
    private val otherUserOnline = MutableStateFlow(false)
    private val isGroup = MutableStateFlow(false)
    private val reactions = MutableStateFlow<Map<UUID, com.ava2lon.tapchat.domain.model.MessageReactionSummary>>(emptyMap())
    private var typingStopJob: Job? = null
    private var typingExpiryJob: Job? = null
    private var typingActive = false
    private val messages = repository.getMessages(conversationId)

    init {
        syncScheduler.enqueue()
        viewModelScope.launch {
            messages.collect { items ->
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

    private val coreUiState = combine(messagesWithReactions, draft, sending, error, loadingOlder, selectedMedia) {
            messageData, text, isSending, messageError, isLoadingOlder, media ->
        ChatScreenUiState(
            conversationId = conversationId,
            messages = messageData.first,
            draft = text,
            isSending = isSending,
            error = messageError,
            isLoadingOlder = isLoadingOlder,
            reactions = messageData.second,
            selectedMedia = media
        )
    }

    private val typingUiState = combine(coreUiState, otherUserTyping) { state, isTyping ->
        state.copy(isOtherUserTyping = isTyping)
    }

    private val presenceUiState = combine(typingUiState, otherUserOnline) { state, isOnline ->
        state.copy(isOtherUserOnline = isOnline)
    }

    val uiState = combine(presenceUiState, isGroup) { state, group ->
        state.copy(isGroup = group)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ChatScreenUiState(conversationId)
    )

    fun loadOlderMessages() {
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
        viewModelScope.launch {
            runCatching { repository.editMessage(messageId, body) }
                .onFailure { error.value = it.message ?: "Message could not be edited." }
        }
    }

    fun deleteMessageForEveryone(messageId: UUID) {
        viewModelScope.launch {
            runCatching { repository.deleteMessageForEveryone(messageId) }
                .onFailure { error.value = it.message ?: "Message could not be deleted." }
        }
    }

    fun deleteMessageForMe(messageId: UUID) {
        viewModelScope.launch {
            runCatching { repository.deleteMessageForMe(messageId) }
                .onFailure { error.value = it.message ?: "Message could not be deleted." }
        }
    }

    fun reactToMessage(messageId: UUID, reaction: String) {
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

    fun send() {
        val body = draft.value.trim()
        if (body.isEmpty() || sending.value) return
        viewModelScope.launch {
            stopTyping()
            sending.value = true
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
