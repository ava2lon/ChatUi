package com.ava2lon.tapchat.domain.usecase

import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import kotlin.test.runBlocking

class GetConversationsTest {

    @Test
    fun `should return conversations from repository`() = runBlocking {
        val expected = listOf(
            ConversationSummary(
                conversationId = java.util.UUID.randomUUID(),
                title = "Chat",
                unreadCount = 0
            )
        )
        val repository: ConversationRepository = mock {
            on { getConversations() } doReturn flowOf(expected)
        }
        val useCase = GetConversations(repository)
        val result = useCase.invoke().first()
        assertThat(result).containsExactlyElementsIn(expected)
    }
}
