package com.ava2lon.tapchat.ui.screens
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.local.ConversationEntity
import com.ava2lon.tapchat.ui.components.ChatItem
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Conversation list screen. Reads from Room via ChatsViewModel (local-first)
 * and supports searching the directory to start new conversations.
 */
@Composable
fun ChatsScreen(
    accountId: String,
    onConversationClicked: (String) -> Unit,
    onNewConversation: () -> Unit,
    viewModel: ChatsViewModel,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }

    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val allConversations = when (state) {
        is ChatsViewModel.ChatsUiState.Success -> state.conversations
        else -> emptyList()
    }
    val conversations = if (searchQuery.isBlank()) allConversations else
        allConversations.filter { (it.title ?: "").lowercase().contains(searchQuery.lowercase()) ||
            (it.lastMessagePreview ?: "").lowercase().contains(searchQuery.lowercase()) }
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(text = "Chats", style = com.ava2lon.tapchat.ui.theme.TapChatType.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search or start new conversation") },
                    singleLine = true,
                    leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingIcon = { if (searchQuery.isNotBlank()) Icon(imageVector = Icons.Default.Clear, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                )
            }
        }

        when {
            isLoading -> {
                LoadingState(modifier = Modifier.fillMaxSize())
            }
            error != null -> {
                ErrorState(message = error, onRetry = {})
            }
            conversations.isEmpty() && searchQuery.isBlank() -> {
                EmptyState(
                    title = "No conversations yet",
                    description = "Start a new message to begin chatting.",
                    action = onNewConversation,
                    actionLabel = "New message",
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.lazy.PaddingValues(horizontal = 12.dp)
                ) {
                    items(
                        items = conversations,
                        key = { it.id }
                    ) { conversation ->
                        ChatItem(
                            title = conversation.title ?: "Conversation",
                            preview = conversation.lastMessagePreview,
                            time = formatTime(conversation.updatedAt),
                            avatarUrl = null,
                            unreadCount = conversation.unreadCount,
                            pinned = false,
                            muted = false,
                            online = false,
                            selected = false,
                            onClick = {
                                viewModel.markConversationRead(conversation.id)
                                onConversationClicked(conversation.id)
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(millis: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
}
