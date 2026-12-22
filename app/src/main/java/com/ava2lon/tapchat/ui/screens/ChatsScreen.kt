package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ava2lon.tapchat.data.local.ConversationEntity
import com.ava2lon.tapchat.ui.components.ChatItem
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class ChatFilter { All, Unread, Pinned }

@Composable
fun ChatsScreen(
    accountId: String,
    onConversationClicked: (String) -> Unit,
    onNewConversation: () -> Unit,
    viewModel: ChatsViewModel,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(ChatFilter.All) }
    var pinnedIds by rememberSaveable { mutableStateOf(setOf<String>()) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val allConversations = (state as? ChatsViewModel.ChatsUiState.Success)?.conversations.orEmpty()
    val query = searchQuery.trim()
    val matching = if (query.isBlank()) allConversations else allConversations.filter {
        it.title.orEmpty().contains(query, ignoreCase = true) ||
            it.lastMessagePreview.orEmpty().contains(query, ignoreCase = true)
    }
    val visible = when (selectedFilter) {
        ChatFilter.All -> matching
        ChatFilter.Unread -> matching.filter { it.unreadCount > 0 }
        ChatFilter.Pinned -> matching.filter { it.id in pinnedIds }
    }.sortedWith(compareByDescending<ConversationEntity> { it.id in pinnedIds }.thenByDescending { it.updatedAt })
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("TapChat", style = TapChatType.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
                Text("Your conversations", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search conversations") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search conversations") },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatFilter.entries.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter.name) }
                )
            }
        }

        when {
            isLoading -> LoadingState(modifier = Modifier.weight(1f).fillMaxWidth())
            error != null -> ErrorState(
                message = error,
                onRetry = viewModel::refresh,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            visible.isEmpty() && query.isNotBlank() -> EmptyState(
                title = "No matching conversations",
                description = "Try another name or message keyword.",
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            visible.isEmpty() && selectedFilter == ChatFilter.Pinned -> EmptyState(
                title = "No pinned conversations",
                description = "Long-press a conversation to pin it on this device.",
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            visible.isEmpty() && selectedFilter == ChatFilter.Unread -> EmptyState(
                title = "You're all caught up",
                description = "Unread conversations will appear here.",
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            visible.isEmpty() -> EmptyState(
                title = "No conversations yet",
                description = "Start a new message to begin chatting.",
                action = onNewConversation,
                actionLabel = "New message",
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                items(visible, key = { it.id }) { conversation ->
                    ChatItem(
                        title = conversation.title ?: "Conversation",
                        preview = conversation.lastMessagePreview,
                        time = formatTime(conversation.updatedAt),
                        unreadCount = conversation.unreadCount,
                        pinned = conversation.id in pinnedIds,
                        onClick = {
                            viewModel.markConversationRead(conversation.id)
                            onConversationClicked(conversation.id)
                        },
                        onLongClick = {
                            pinnedIds = if (conversation.id in pinnedIds) pinnedIds - conversation.id
                            else pinnedIds + conversation.id
                        }
                    )
                }
            }
        }
    }
}

private fun formatTime(millis: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
