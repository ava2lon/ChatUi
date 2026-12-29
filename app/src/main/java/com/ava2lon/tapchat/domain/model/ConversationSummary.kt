package com.ava2lon.tapchat.domain.model

import java.util.UUID

data class ConversationSummary(
    val conversationId: UUID,
    val title: String,
    val avatarUrl: String? = null,
    val lastMessagePreview: String? = null,
    val lastMessageAt: Long = 0,
    val unreadCount: Int = 0,
    val isGroup: Boolean = false,
    val description: String? = null
)
