package com.ava2lon.tapchat.feature.chats

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.Observer
import com.ava2lon.tapchat.domain.model.ConversationSummary
import com.ava2lon.tapchat.domain.usecase.GetConversations
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class ChatsViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var viewModel: ChatsViewModel

    @Before
    fun setUp() {
        val getConversations: GetConversations = mock {
            on { invoke() } doReturn flowOf(emptyList())
        }
        viewModel = ChatsViewModel(getConversations)
    }

    @Test
    fun `initial state should be loading with empty conversations`() {
        val states = mutableListOf<ChatsScreenUiState>()
        viewModel.uiState.observeForever(Observer { states.add(it) })
        Thread.sleep(150)
        val last = states.lastOrNull()
        assertThat(last?.isLoading).isTrue()
        assertThat(last?.conversations).isEmpty()
    }

    @Test
    fun `success state should contain loaded conversations`() {
        val conversations = listOf(
            ConversationSummary(
                conversationId = java.util.UUID.randomUUID(),
                title = "Test Chat",
                unreadCount = 1
            )
        )
        val getConversations: GetConversations = mock {
            on { invoke() } doReturn flowOf(conversations)
        }
        val vm = ChatsViewModel(getConversations)
        val states = mutableListOf<ChatsScreenUiState>()
        vm.uiState.observeForever(Observer { states.add(it) })
        Thread.sleep(250)
        val success = states.lastOrNull()
        assertThat(success?.conversations).hasSize(1)
        assertThat(success?.isLoading).isFalse()
    }
}
