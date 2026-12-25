package com.ava2lon.tapchat.feature.chats

import com.ava2lon.tapchat.domain.model.ConversationSummary

data class ChatsScreenUiState(
    val conversations: List<ConversationSummary> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val query: String = ""
)
