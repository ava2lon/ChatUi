package com.ava2lon.tapchat.domain.repository

import com.ava2lon.tapchat.domain.model.MessageModel
import kotlinx.coroutines.flow.Flow

interface MessageRepository {
    fun getMessages(conversationId: String): Flow<List<MessageModel>>
    suspend fun sendMessage(conversationId: String, body: String)
}
