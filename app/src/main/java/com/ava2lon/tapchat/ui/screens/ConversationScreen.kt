package com.ava2lon.tapchat.ui.screens
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.local.MessageEntity
import com.ava2lon.tapchat.ui.components.MessageBubble
import com.ava2lon.tapchat.ui.components.MessageInput
import com.ava2lon.tapchat.ui.components.MessageStatus
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.viewmodel.ConversationViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Conversation screen. WhatsApp-style message list with branded outgoing
 * bubbles, surface incoming bubbles, delivery/read status and a sticky input.
 * Backed by ConversationViewModel (local-first Room + Supabase sync).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    accountId: String,
    conversationId: String,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    viewModel: ConversationViewModel,
    modifier: Modifier = Modifier
) {
    var draft by remember { mutableStateOf("") }
    var isVoiceRecording by remember { mutableStateOf(false) }

    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val messages = when (state) {
        is ConversationViewModel.ConversationUiState.Success -> state.messages
        else -> emptyList()
    }
    val error = (state as? ConversationViewModel.ConversationUiState.Error)?.error
    val isLoading = state is ConversationViewModel.ConversationUiState.Loading

    Column(modifier = modifier.fillMaxSize()) {
        androidx.compose.material3.TopAppBar(
            title = {
                Column {
                    Text(text = "Conversation", style = TapChatType.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(text = "online", style = TapChatType.bodySmall, color = TapChatPalette.Online())
                }
            },
            navigationIcon = {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                }
            },
            actions = {
                Icon(imageVector = Icons.Default.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(imageVector = Icons.Default.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(imageVector = Icons.Default.MoreVert, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            modifier = Modifier.fillMaxWidth()
        )

        when {
            isLoading -> LoadingState(modifier = Modifier.fillMaxSize())
            error != null -> {
                ErrorState(message = error, onRetry = { viewModel.markRead() })
            }
            messages.isEmpty() -> EmptyState(
                title = "Start the conversation",
                description = "Send the first message.",
                modifier = Modifier.fillMaxSize()
            )
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(items = messages, key = { it.id }) { message ->
                        val isOutgoing = message.senderId == accountId
                        MessageBubble(
                            message = message.body,
                            senderName = if (isOutgoing || message.senderId == accountId) null else "Contact",
                            time = formatTime(message.createdAt),
                            isOutgoing = isOutgoing,
                            status = viewModel.statusFor(message.syncState),
                            modifier = Modifier
                        )
                    }
                }
            }
        }

        MessageInput(
            draft = draft,
            onDraftChange = {
                draft = it
                viewModel.updateDraft(it)
            },
            onSend = {
                draft = ""
                viewModel.updateDraft("")
                viewModel.sendMessage()
            },
            onAttach = { /* attachment picker */ },
            onVoicePressed = { isVoiceRecording = it },
            isVoiceRecording = isVoiceRecording,
            enabled = true
        )
    }
}

private fun formatTime(millis: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
}
