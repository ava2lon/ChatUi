package com.ava2lon.tapchat.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon

import androidx.compose.material3.FloatingActionButton
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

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
import com.ava2lon.tapchat.ui.components.animations.PressFeedback
import com.ava2lon.tapchat.ui.components.animations.ScreenFadeTransition
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.Divider

/**
 * Conversation list screen. Reads from Room via ChatsViewModel (local-first)
 * and supports searching the directory to start new conversations.
 *
 * Pinned/archived states are tracked as UI state here. Persisting them to the
 * backend requires additional schema/RPC support that is not yet present, so
 * they are documented as a missing backend requirement rather than faked.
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
    var filter by remember { mutableStateOf(ChatFilter.All) }

    // UI-only pinned conversation ids (not yet persisted to backend).
    var pinnedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // UI-only muted conversation ids
    var mutedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var archivedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deletedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    fun togglePin(id: String) { pinnedIds = if (id in pinnedIds) pinnedIds - id else pinnedIds + id }
    fun toggleMute(id: String) { mutedIds = if (id in mutedIds) mutedIds - id else mutedIds + id }
    fun archive(id: String) { archivedIds = archivedIds + id }
    fun delete(id: String) { deletedIds = deletedIds + id }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentState = state
    val allConversations = (currentState as? ChatsViewModel.ChatsUiState.Success)?.conversations.orEmpty()
    val visibleConversations = allConversations.filterNot { it.id in archivedIds || it.id in deletedIds }
    val conversations = if (searchQuery.isBlank()) visibleConversations else
        visibleConversations.filter { (it.title ?: "").lowercase().contains(searchQuery.lowercase()) ||
            (it.lastMessagePreview ?: "").lowercase().contains(searchQuery.lowercase()) }
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    val pinned = conversations.filter { it.id in pinnedIds }
    val unpinned = conversations.filter { it.id !in pinnedIds }
    val unread = unpinned.filter { it.unreadCount > 0 }

    ScreenFadeTransition {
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

        // Filter chips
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
                    // Pinned section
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
                                    PressFeedback(
                                        onClick = { onConversationClicked(conversation.id) },
                                        modifier = Modifier
                                    ) {
                                        ChatRow(
                                            conversation = conversation,
                                            pinned = true,
                                            onClick = { onConversationClicked(conversation.id) },
                                            pinnedIds = pinnedIds,
                                            mutedIds = mutedIds,
                                            onTogglePin = { togglePin(conversation.id) },
                                            onArchive = { archive(conversation.id) },
                                            onMute = { toggleMute(conversation.id) },
                                            onDelete = { delete(conversation.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Unread section (when not filtering to pinned)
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
                                ChatRow(
                                    conversation = conversation,
                                    pinned = conversation.id in pinnedIds,
                                    pinnedIds = pinnedIds,
                                    mutedIds = mutedIds,
                                    onTogglePin = { togglePin(conversation.id) },
                                    onClick = { onConversationClicked(conversation.id) },
                                    onArchive = { archive(conversation.id) },
                                    onMute = { toggleMute(conversation.id) },
                                    onDelete = { delete(conversation.id) }
                                )
                            }
                        }
                    }

                    // Main list
                    val shown = when (filter) {
                        ChatFilter.All -> unpinned.filter { it.unreadCount == 0 }
                        ChatFilter.Unread -> unread
                        ChatFilter.Pinned -> pinned
                    }
                    shown.forEach { conversation ->
                        item {
                            ChatRow(
                                conversation = conversation,
                                pinned = conversation.id in pinnedIds,
                                pinnedIds = pinnedIds,
                                mutedIds = mutedIds,
                                onTogglePin = { togglePin(conversation.id) },
                                onClick = { onConversationClicked(conversation.id) },
                                onArchive = { archive(conversation.id) },
                                onMute = { toggleMute(conversation.id) },
                                onDelete = { delete(conversation.id) }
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
}

@Composable
fun ChatRow(
    conversation: ConversationEntity,
    pinned: Boolean,
    pinnedIds: Set<String>,
    mutedIds: Set<String>,
    onTogglePin: (String) -> Unit,
    onClick: () -> Unit,
    onArchive: (String) -> Unit,
    onMute: () -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val time = formatTime(conversation.updatedAt)
    val avatarUrl: String? = null
    val online = false

    ChatItem(
        title = conversation.title ?: "Conversation",
        preview = conversation.lastMessagePreview.orEmpty(),
        time = time,
        avatarUrl = avatarUrl,
        unreadCount = conversation.unreadCount,
        pinned = pinned,
        muted = conversation.id in mutedIds,
        online = online,
        selected = false,
        onClick = onClick,
        modifier = modifier
    )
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
private fun ChatFilterChip(
    label: String,
    value: ChatFilter,
    current: ChatFilter,
    onClick: (ChatFilter) -> Unit
) {
    val selected = current == value
    FilterChip(
        selected = selected,
        onClick = { onClick(value) },
        label = { Text(text = label, color = if (selected) com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand else MaterialTheme.colorScheme.onSurfaceVariant) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (selected) com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
            selectedContainerColor = com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand.copy(alpha = 0.15f)
        )
    )
}
