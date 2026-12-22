package com.ava2lon.tapchat.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.LocalAttachmentRepository
import com.ava2lon.tapchat.data.local.LocalMessageRepository
import com.ava2lon.tapchat.data.local.MessageWorkScheduler
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.MessageRealtimeListener
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.ui.components.MessageStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.InputStream

/**
 * Conversation state and messaging operations. Messages are read from Room
 * (local-first); outgoing messages are queued locally and synced via
 * WorkManager/Supabase so messaging works offline.
 */
class ConversationViewModel(
    private val dao: ChatDao,
    private val accountId: String,
    private val conversationId: String,
    private val directoryRepository: DirectoryRepository,
    private val syncRepository: MessageSyncRepository,
    private val realtimeListener: MessageRealtimeListener,
    private val context: android.content.Context
) : ViewModel() {

    private val _uiState = MutableStateFlow<ConversationUiState>(ConversationUiState.Loading)
    val uiState: StateFlow<ConversationUiState> = _uiState.asStateFlow()

    private val localAttachmentRepository = LocalAttachmentRepository(dao)
    private var messages = emptyList<com.ava2lon.tapchat.data.local.MessageEntity>()

    var draft by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            dao.observeMessages(accountId, conversationId).collect { list ->
                messages = list.sortedBy { it.createdAt }
                _uiState.value = ConversationUiState.Success(messages = messages, error = null)
            }
        }
        viewModelScope.launch {
            syncRepository.syncMessagesAfter(accountId, conversationId)
        }
        viewModelScope.launch {
            realtimeListener.observeConversation(
                conversationId = conversationId,
                onInsert = { /* persisted via Room flow above */ }
            )
        }
    }

    fun updateDraft(draft: String) {
        this.draft = draft
    }

    fun sendMessage() {
        val body = draft.trim()
        if (body.isBlank()) return
        viewModelScope.launch {
            try {
                LocalMessageRepository(dao).queueOutgoingMessage(
                    accountId = accountId,
                    conversationId = conversationId,
                    senderId = accountId,
                    body = body
                )
                draft = ""
                MessageWorkScheduler.enqueueOutbox(context)
                _uiState.value = ConversationUiState.Success(messages = messages, error = null)
            } catch (e: Exception) {
                _uiState.value = ConversationUiState.Error(error = e.message ?: "Message could not be queued.")
            }
        }
    }

    fun queueAttachment(
        input: InputStream,
        fileName: String,
        mimeType: String,
        declaredSize: Long?,
        caption: String = ""
    ) {
        viewModelScope.launch {
            val result = runCatching {
                localAttachmentRepository.queueFromStream(
                    context = context,
                    accountId = accountId,
                    conversationId = conversationId,
                    senderId = accountId,
                    displayName = fileName,
                    mimeType = mimeType,
                    input = input,
                    declaredSize = declaredSize,
                    caption = caption
                )
            }
            if (result.isFailure) {
                _uiState.value = ConversationUiState.Error(
                    error = result.exceptionOrNull()?.message ?: "Attachment could not be queued."
                )
                return@launch
            }
            MessageWorkScheduler.enqueueAttachmentOutbox(context)
            _uiState.value = ConversationUiState.Success(messages = messages, error = null)
        }
    }

    fun markRead() {
        viewModelScope.launch {
            runCatching { directoryRepository.markConversationRead(accountId, conversationId) }
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            val state = dao.getMessageSyncState(accountId, messageId)
            if (state == null) return@launch
            dao.updateSyncState(accountId = accountId, messageId = messageId, state = "DELETED")
        }
    }

    fun editMessage(messageId: String, newBody: String) {
        viewModelScope.launch {
            dao.updateSyncState(accountId = accountId, messageId = messageId, state = "SENT")
        }
    }

    /**
     * Maps a local sync state to a display status. Pure and testable.
     */
    fun statusFor(syncState: String): MessageStatus = when (syncState) {
        "PENDING" -> MessageStatus.Sending
        "SENT" -> MessageStatus.Sent
        "DELIVERED" -> MessageStatus.Delivered
        "READ" -> MessageStatus.Read
        "FAILED" -> MessageStatus.Failed
        else -> MessageStatus.Sent
    }

    sealed class ConversationUiState {
        object Loading : ConversationUiState()
        data class Success(
            val messages: List<com.ava2lon.tapchat.data.local.MessageEntity> = emptyList(),
            val error: String? = null
        ) : ConversationUiState()
        data class Error(val error: String) : ConversationUiState()
    }
}
