package com.ava2lon.tapchat.feature.chats

import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.usecase.GetConversations
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class ChatsViewModelTest {
    @Test
    fun initialStateIsLoadingAndEmpty() = runTest {
        val useCase = mock<GetConversations>()
        whenever(useCase.invoke()).thenReturn(flowOf(emptyList()))
        val viewModel = ChatsViewModel(useCase)

        assertThat(viewModel.uiState.value.isLoading).isTrue()
        assertThat(viewModel.uiState.value.conversations).isEmpty()
    }

    @Test
    fun emittedConversationsBecomeVisible() = runTest {
        val expected = listOf(
            ConversationSummary(
                conversationId = java.util.UUID.randomUUID(),
                title = "Test Chat",
                unreadCount = 1
            )
        )
        val useCase = mock<GetConversations>()
        whenever(useCase.invoke()).thenReturn(flowOf(expected))
        val viewModel = ChatsViewModel(useCase)

        val loadedState = viewModel.uiState.first { !it.isLoading }

        assertThat(loadedState.conversations).containsExactlyElementsIn(expected)
    }
}
