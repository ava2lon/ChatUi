package com.ava2lon.tapchat.ui.screens

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ava2lon.tapchat.AttachmentContent
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.components.MessageBubble
import com.ava2lon.tapchat.ui.components.MessageInput
import com.ava2lon.tapchat.ui.viewmodel.ConversationViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    accountId: String,
    conversationId: String,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    viewModel: ConversationViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val client = remember { SupabaseClientProvider.get() }
    var draft by rememberSaveable(conversationId) { mutableStateOf(viewModel.draft) }
    var searchExpanded by rememberSaveable(conversationId) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(conversationId) { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages = (state as? ConversationViewModel.ConversationUiState.Success)?.messages.orEmpty()
    val error = (state as? ConversationViewModel.ConversationUiState.Error)?.error
    val isLoading = state is ConversationViewModel.ConversationUiState.Loading
    val visibleMessages = if (searchQuery.isBlank()) messages else {
        messages.filter { it.body.contains(searchQuery, ignoreCase = true) }
    }

    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            var displayName = "attachment"
            var declaredSize: Long? = null
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) declaredSize = cursor.getLong(sizeIndex)
                    }
                }
            val stream = runCatching { resolver.openInputStream(uri) }.getOrNull()
            if (stream == null) {
                Toast.makeText(context, "Unable to open this attachment.", Toast.LENGTH_SHORT).show()
            } else {
                viewModel.queueAttachment(stream, displayName, mimeType, declaredSize)
            }
        }
    }

    LaunchedEffect(messages.size, searchQuery) {
        if (searchQuery.isBlank() && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                if (searchExpanded) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search messages") },
                        singleLine = true,
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        }
                    )
                } else {
                    Column {
                        Text("Conversation", style = MaterialTheme.typography.titleMedium)
                        Text("TapChat", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) searchQuery = ""
                }) {
                    Icon(Icons.Default.Search, contentDescription = "Search in conversation")
                }
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Conversation options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Mark as read") },
                        onClick = {
                            menuExpanded = false
                            viewModel.markRead()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Conversation info") },
                        onClick = {
                            menuExpanded = false
                            Toast.makeText(context, "Conversation ID: $conversationId", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            }
        )

        when {
            isLoading -> LoadingState(modifier = Modifier.weight(1f).fillMaxWidth())
            error != null -> ErrorState(
                message = error,
                onRetry = { viewModel.markRead() },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            visibleMessages.isEmpty() && searchQuery.isNotBlank() -> EmptyState(
                title = "No matching messages",
                description = "Try a different word or phrase.",
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            visibleMessages.isEmpty() -> EmptyState(
                title = "Start the conversation",
                description = "Send a message or share a file.",
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(visibleMessages, key = { it.id }) { message ->
                    val isOutgoing = message.senderId == accountId
                    Column {
                        MessageBubble(
                            message = message.body.ifBlank { message.fileName ?: "Attachment" },
                            senderName = if (isOutgoing) null else "Contact",
                            time = formatTime(message.createdAt),
                            isOutgoing = isOutgoing,
                            status = viewModel.statusFor(message.syncState)
                        )
                        if (message.messageType != "text" && message.messageType != "system") {
                            AttachmentContent(
                                message = message,
                                client = client,
                                onError = { errorText ->
                                    Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }

        MessageInput(
            draft = draft,
            onDraftChange = { value ->
                draft = value
                viewModel.updateDraft(value)
            },
            onSend = {
                viewModel.updateDraft(draft)
                viewModel.sendMessage()
                draft = ""
                viewModel.updateDraft("")
            },
            onAttach = { attachmentPicker.launch(arrayOf("*/*")) },
            onVoicePressed = {
                Toast.makeText(context, "Voice recording is not available yet.", Toast.LENGTH_SHORT).show()
            },
            enabled = true,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

private fun formatTime(millis: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
