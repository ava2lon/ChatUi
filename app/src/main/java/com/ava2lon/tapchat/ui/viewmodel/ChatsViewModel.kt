package com.ava2lon.tapchat.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.ConversationEntity
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.ProfileDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ChatsViewModel(
    private val dao: ChatDao,
    private val directoryRepository: DirectoryRepository,
    private val accountId: String
) : ViewModel() {
    private val _uiState = MutableStateFlow<ChatsUiState>(ChatsUiState.Loading)
    val uiState: StateFlow<ChatsUiState> = _uiState.asStateFlow()
    private var searchQuery: String = ""
    private val conversationsFlow = dao.observeConversations(accountId)

    init {
        viewModelScope.launch {
            conversationsFlow.collect { list ->
                _uiState.value = ChatsUiState.Success(
                    conversations = list,
                    query = searchQuery,
                    error = null
                )
            }
        }
        refresh()
    }

    /** Refresh the authenticated inbox through the existing RLS-aware RPC. */
    fun refresh() {
        viewModelScope.launch {
            runCatching { directoryRepository.refreshConversations(accountId) }
                .onFailure { error ->
                    if (_uiState.value !is ChatsUiState.Success) {
                        _uiState.value = ChatsUiState.Error(error.message ?: "Unable to refresh conversations.")
                    }
                }
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery = query
        searchProfiles(query)
    }

    fun searchProfiles(query: String) {
        viewModelScope.launch {
            val result = runCatching { directoryRepository.searchProfiles(query) }
            if (result.isFailure) {
                _uiState.value = ChatsUiState.Error(result.exceptionOrNull()?.message ?: "Search failed")
            } else {
                _uiState.value = ChatsUiState.Success(
                    conversations = emptyList(),
                    query = query,
                    searchResults = result.getOrDefault(emptyList()),
                    error = null
                )
            }
        }
    }

    fun createDirectConversation(otherUserId: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val id = runCatching { directoryRepository.createDirectConversation(otherUserId) }.getOrNull()
            onResult(id)
        }
    }

    fun createGroupConversation(title: String, participantIds: List<String>, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val id = runCatching { directoryRepository.createGroupConversation(title, participantIds) }.getOrNull()
            onResult(id)
        }
    }

    fun markConversationRead(conversationId: String) {
        viewModelScope.launch {
            runCatching { directoryRepository.markConversationRead(accountId, conversationId) }
        }
    }

    sealed class ChatsUiState {
        object Loading : ChatsUiState()
        data class Success(
            val conversations: List<ConversationEntity> = emptyList(),
            val query: String = "",
            val searchResults: List<ProfileDto> = emptyList(),
            val error: String? = null
        ) : ChatsUiState()
        data class Error(val error: String) : ChatsUiState()
    }
}
