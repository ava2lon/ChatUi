package com.ava2lon.tapchat.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import androidx.activity.compose.*

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Chip
import androidx.compose.material3.ChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.runtime.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.compose.material3.Divider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    accountId: String,
    onConversationClicked: (String) -> Unit,
    onNewConversation: () -> Unit,
    viewModel: ChatsViewModel,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    val filter by remember { mutableStateOf<ChatFilter>(ChatFilter.All) }

    val pinnedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val mutedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val allConversations = when (state) {
        is ChatsViewModel.ChatsUiState.Success -> state.conversations
        else -> emptyList()
    }
    val conversations = if (searchQuery.isBlank()) allConversations else
        allConversations.filter { (it.title ?: "").lowercase().contains(searchQuery.lowercase()) ||
            (it.lastMessagePreview ?: "").lowercase().contains(searchQuery.lowercase()) }
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    val pinned = conversations.filter { it.id in pinnedIds }
    val unpinned = conversations.filter { it.id !in pinnedIds }
    val unread = unpinned.filter { it.unreadCount > 0 }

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
                    onValueChange = { searchQuery = it;
                        if (it.isNotBlank()) viewModel.searchProfiles(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search or start new conversation") },
                    singleLine = true,
                    leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingIcon = { if (searchQuery.isNotBlank()) Icon(imageVector = Icons.Default.Clear, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChatFilterChip("All", ChatFilter.All, filter) { filter = it }
            Spacer(Modifier.width(8.dp))
            ChatFilterChip("Unread", ChatFilter.Unread, filter) { filter = it }
            Spacer(Modifier.width(8.dp))
            ChatFilterChip("Pinned", ChatFilter.Pinned, filter) { filter = it }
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
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    if (filter == ChatFilter.All || filter == ChatFilter.Pinned) {
                        if (pinned.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Pinned",
                                    style = TapChatType.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                            pinned.forEach { conversation ->
                                item {
                                    PressChatRow(
                                        conversation = conversation,
                                        pinned = true,
                                        pinnedIds = pinnedIds,
                                        mutedIds = mutedIds,
                                        onTogglePin = { togglePin(it.id) },
                                        onClick = { onConversationClicked(conversation.id) },
                                        onArchive = { archive(conversation.id) },
                                        onMute = { toggleMute(it.id) },
                                        onDelete = { delete(conversation.id) },
                                        onConversationClicked = onConversationClicked
                                    )
                                }
                            }
                        }
                    }

                    if (filter == ChatFilter.All && unread.isNotEmpty()) {
                        item {
                            Text(
                                text = "Unread",
                                style = TapChatType.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                        unread.forEach { conversation ->
                            item {
                                PressChatRow(
                                    conversation = conversation,
                                    pinned = conversation.id in pinnedIds,
                                    pinnedIds = pinnedIds,
                                    mutedIds = mutedIds,
                                    onTogglePin = { togglePin(it.id) },
                                    onClick = { onConversationClicked(conversation.id) },
                                    onArchive = { archive(conversation.id) },
                                    onMute = { toggleMute(conversation.id) },
                                    onDelete = { delete(conversation.id) },
                                    onConversationClicked = onConversationClicked
                                )
                            }
                        }
                    }

                    val shown = when (filter) {
                        ChatFilter.All -> unpinned.filter { it.unreadCount == 0 }
                        ChatFilter.Unread -> unread
                        ChatFilter.Pinned -> pinned
                    }
                    shown.forEach { conversation ->
                        item {
                            PressChatRow(
                                conversation = conversation,
                                pinned = conversation.id in pinnedIds,
                                pinnedIds = pinnedIds,
                                mutedIds = mutedIds,
                                onTogglePin = { togglePin(conversation.id) },
                                onClick = { onConversationClicked(conversation.id) },
                                onArchive = { archive(conversation.id) },
                                onMute = { toggleMute(conversation.id) },
                                onDelete = { delete(conversation.id) },
                                onConversationClicked = onConversationClicked
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNewConversation,
            containerColor = com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
        ) {
            Icon(imageVector = Icons.Default.Edit, contentDescription = "New message", tint = Color.White)
        }
    }
}

@Composable
fun PressChatRow(
    conversation: ConversationEntity,
    pinned: Boolean,
    pinnedIds: Set<String>,
    mutedIds: Set<String>,
    onTogglePin: (String) -> Unit,
    onClick: () -> Unit,
    onArchive: (String) -> Unit,
    onMute: () -> Unit,
    onDelete: (String) -> Unit,
    onConversationClicked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val time = formatTime(conversation.updatedAt)
    val avatarUrl: String? = null
    val online = false
    val muted = conversation.id in mutedIds

    com.ava2lon.tapchat.ui.components.animations.PressFeedback(
        onClick = onClick,
        modifier = Modifier
    ) {
        com.ava2lon.tapchat.ui.components.ChatItem(
            title = conversation.title ?: "Conversation",
            preview = conversation.lastMessagePreview,
            time = time,
            avatarUrl = avatarUrl,
            unreadCount = conversation.unreadCount,
            pinned = pinned,
            muted = muted,
            online = online,
            selected = false,
            onClick = onClick,
            modifier = modifier
        )
    }
}

private fun togglePin(id: String) { }
private fun toggleMute(id: String) { }
private fun archive(id: String) { }
private fun delete(id: String) { }

private fun formatTime(millis: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
}

private enum class ChatFilter { All, Unread, Pinned }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatFilterChip(
    label: String,
    value: ChatFilter,
    current: ChatFilter,
    onClick: (ChatFilter) -> Unit
) {
    val selected = current == value
    Chip(
        onClick = { onClick(value) },
        selected = selected,
        modifier = Modifier,
        colors = ChipDefaults.colors(
            containerColor = if (selected) com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
            selectedContainerColor = com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand.copy(alpha = 0.15f)
        )
    ) {
        Text(text = label, color = if (selected) com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
