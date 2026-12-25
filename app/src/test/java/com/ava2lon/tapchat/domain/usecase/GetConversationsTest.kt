package com.ava2lon.tapchat.domain.usecase

import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class GetConversationsTest {
    @Test
    fun returnsConversationsFromRepository() {
        runBlocking {
            val expected = listOf(
                ConversationSummary(
                    conversationId = java.util.UUID.randomUUID(),
                    title = "Chat",
                    unreadCount = 0
                )
            )
            val repository = mock<ConversationRepository>()
            whenever(repository.getConversations()).thenReturn(flowOf(expected))

            val result = GetConversations(repository).invoke().first()
            assertThat(result).containsExactlyElementsIn(expected)
        }
    }
}
