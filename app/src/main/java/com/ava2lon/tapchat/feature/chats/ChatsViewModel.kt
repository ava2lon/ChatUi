package com.ava2lon.tapchat.feature.chats

import androidx.hilt.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.usecase.GetConversations
import dagger.hilt.android.lifecycle.HiltViewModelFactory
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChatsViewModel @Inject constructor(
    private val getConversations: GetConversations
) : ViewModel() {
    val uiState: StateFlow<ChatsScreenUiState> = getConversations.invoke()
        .map { conversations ->
            ChatsScreenUiState(conversations = conversations, isLoading = false)
        }
        .stateIn(
            scope = viewModelScope,
            started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000),
            initialValue = ChatsScreenUiState(isLoading = true)
        )

    fun onSearch(query: String) {
        // Filter is applied in UI layer from the query; kept here for future remote search.
    }

    fun onNewChat() {
        // Navigation to new-chat flow handled by the shell (Phase 2).
    }
}
