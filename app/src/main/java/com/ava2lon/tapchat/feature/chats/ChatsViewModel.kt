package com.ava2lon.tapchat.feature.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.usecase.GetConversations
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ChatsScreenUiState(
    val isLoading: Boolean = true,
    val conversations: List<ConversationSummary> = emptyList(),
    val query: String = "",
    val errorMessage: String? = null
)

@HiltViewModel
class ChatsViewModel @Inject constructor(
    getConversations: GetConversations
) : ViewModel() {
    private val query = MutableStateFlow("")

    val uiState = combine(getConversations.invoke(), query) { conversations, searchQuery ->
        val filtered = if (searchQuery.isBlank()) conversations else {
            conversations.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
        ChatsScreenUiState(isLoading = false, conversations = filtered, query = searchQuery)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatsScreenUiState()
    )

    fun onSearch(value: String) {
        query.value = value
    }
}
