package com.ava2lon.tapchat.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.ConversationEntity
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.ProfileDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Conversation list state. Conversations are read from Room (local-first) and
 * kept in sync with Supabase by the background workers and realtime listener.
 */
class ChatsViewModel(
    private val dao: ChatDao,
    private val directoryRepository: DirectoryRepository,
    private val accountId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow<ChatsUiState>(ChatsUiState.Loading)
    val uiState: StateFlow<ChatsUiState> = _uiState.asStateFlow()

    private var directorySearchJob: Job? = null
    private var directorySearchSnapshot: List<ProfileDto> = emptyList()
    private var conversationSnapshot: List<ConversationEntity> = emptyList()
    private var isDirectorySearchActive: Boolean = false

    private val conversationsFlow = dao.observeConversations(accountId)

    init {
        viewModelScope.launch {
            conversationsFlow.collect { list ->
                conversationSnapshot = list
                // Do not let an inbox refresh overwrite an active directory search.
                if (!isDirectorySearchActive) {
                    _uiState.value = ChatsUiState.Success(
                        conversations = list,
                        query = "",
                        error = null
                    )
                }
            }
        }
    }

    fun searchProfiles(query: String) = searchDirectory(query, SearchType.Name)

    /** Search users by phone number (WhatsApp-style discovery). */
    fun searchByPhone(phone: String) = searchDirectory(phone, SearchType.Phone)

    /** Search users by username (Telegram-style discovery). */
    fun searchByUsername(username: String) = searchDirectory(username, SearchType.Username)

    /**
     * Debounced, cancellable directory search. Cancelling the previous job
     * prevents a slow response for an old query from replacing newer results.
     */
    private fun searchDirectory(rawQuery: String, type: SearchType) {
        val query = when (type) {
            SearchType.Name -> rawQuery.trim()
            SearchType.Phone -> rawQuery.trim().filter { it.isDigit() || it == '+' }
            SearchType.Username -> rawQuery.trim().removePrefix("@").trim()
        }

        directorySearchJob?.cancel()
        if (query.isEmpty()) {
            clearDirectorySearch()
            return
        }
        isDirectorySearchActive = true

        val minimumLength = when (type) {
            SearchType.Name -> 2
            SearchType.Phone -> 7
            SearchType.Username -> 3
        }
        if (query.length < minimumLength) {
            directorySearchSnapshot = emptyList()
            _uiState.value = ChatsUiState.Success(
                conversations = conversationSnapshot,
                query = query,
                searchResults = emptyList(),
                searchType = type,
                isSearching = false
            )
            return
        }

        directorySearchJob = viewModelScope.launch {
            _uiState.value = ChatsUiState.Success(
                conversations = conversationSnapshot,
                query = query,
                searchResults = directorySearchSnapshot,
                searchType = type,
                isSearching = true
            )
            delay(350)

            val result = try {
                Result.success(
                    when (type) {
                        SearchType.Name -> directoryRepository.searchProfiles(query)
                        SearchType.Phone -> directoryRepository.searchProfilesByPhone(query)
                        SearchType.Username -> directoryRepository.searchProfilesByUsername(query)
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }

            result.fold(
                onSuccess = { profiles ->
                    directorySearchSnapshot = profiles
                    _uiState.value = ChatsUiState.Success(
                        conversations = conversationSnapshot,
                        query = query,
                        searchResults = profiles,
                        searchType = type,
                        isSearching = false
                    )
                },
                onFailure = { error ->
                    _uiState.value = ChatsUiState.Error(
                        error = error.message ?: "Directory search failed. Check your connection and try again."
                    )
                }
            )
        }
    }

    fun clearDirectorySearch() {
        directorySearchJob?.cancel()
        directorySearchJob = null
        isDirectorySearchActive = false
        directorySearchSnapshot = emptyList()
        _uiState.value = ChatsUiState.Success(
            conversations = conversationSnapshot,
            query = "",
            searchResults = emptyList(),
            isSearching = false
        )
    }

    /**
     * Run batch matching only after the user explicitly approves contact discovery.
     * The repository sends normalized phone digits, never local contact names.
     */
    fun findContactsByPhones(phones: List<String>) {
        directorySearchJob?.cancel()
        isDirectorySearchActive = true
        directorySearchJob = viewModelScope.launch {
            _uiState.value = ChatsUiState.Success(
                conversations = conversationSnapshot,
                query = "contacts",
                searchResults = emptyList(),
                isSearching = true
            )
            val result = try {
                Result.success(directoryRepository.searchProfilesByPhones(phones))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { profiles ->
                    directorySearchSnapshot = profiles
                    _uiState.value = ChatsUiState.Success(
                        conversations = conversationSnapshot,
                        query = "contacts",
                        searchResults = profiles,
                        isSearching = false
                    )
                },
                onFailure = { error ->
                    _uiState.value = ChatsUiState.Error(
                        error = error.message ?: "Contact matching failed. Check your connection and try again."
                    )
                }
            )
        }
    }

    fun createDirectConversation(otherUserId: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                directoryRepository.createDirectConversation(otherUserId)
            }
            onResult(result.getOrNull())
            result.exceptionOrNull()?.let { error ->
                _uiState.value = ChatsUiState.Error(
                    error.message ?: "Could not create conversation. Try again."
                )
            }
        }
    }

    fun createGroupConversation(
        title: String,
        participantIds: List<String>,
        onResult: (String?) -> Unit
    ) {
        viewModelScope.launch {
            val result = runCatching {
                directoryRepository.createGroupConversation(title, participantIds)
            }
            onResult(result.getOrNull())
            result.exceptionOrNull()?.let { error ->
                _uiState.value = ChatsUiState.Error(
                    error.message ?: "Could not create group. Try again."
                )
            }
        }
    }

    fun markConversationRead(conversationId: String) {
        viewModelScope.launch {
            runCatching {
                directoryRepository.markConversationRead(accountId, conversationId)
            }
        }
    }

    sealed class ChatsUiState {
        object Loading : ChatsUiState()

        data class Success(
            val conversations: List<ConversationEntity> = emptyList(),
            val query: String = "",
            val searchResults: List<ProfileDto> = emptyList(),
            val searchType: SearchType = SearchType.Name,
            val isSearching: Boolean = false,
            val error: String? = null
        ) : ChatsUiState()

        data class Error(val error: String) : ChatsUiState()
    }

    enum class SearchType { Name, Phone, Username }
}
