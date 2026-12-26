package com.ava2lon.tapchat.feature.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.usecase.GetConversations
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class ChatsViewModel @Inject constructor(
    getConversations: GetConversations
) : ViewModel() {
    private val query = MutableStateFlow("")

    val uiState = combine(getConversations.invoke(), query) { conversations, searchQuery ->
        val filtered = if (searchQuery.isBlank()) conversations else {
            conversations.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
        ChatsScreenUiState(
            isLoading = false,
            conversations = filtered,
            query = searchQuery
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0),
        initialValue = ChatsScreenUiState(isLoading = true)
    )

    fun onSearch(value: String) {
        query.value = value
    }
}
