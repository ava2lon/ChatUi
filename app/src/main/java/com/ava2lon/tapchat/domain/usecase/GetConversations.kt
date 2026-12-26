package com.ava2lon.tapchat.domain.usecase

import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import kotlinx.coroutines.flow.Flow

class GetConversations(private val repository: ConversationRepository) {
    fun invoke(): Flow<List<ConversationSummary>> = repository.getConversations()
}
