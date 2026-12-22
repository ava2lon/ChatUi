package com.ava2lon.tapchat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.LocalMessageRepository
import com.ava2lon.tapchat.data.local.MessageWorkScheduler
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.MessageRealtimeListener
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

@Composable
fun ConversationScreen(
    accountId: String,
    conversationId: String,
    dao: ChatDao,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val client = remember { SupabaseClientProvider.get() }
    val syncRepository = remember(client, dao) { MessageSyncRepository(client, dao) }
    val directoryRepository = remember(client, dao) { DirectoryRepository(client, dao) }
    val messages by dao.observeMessages(accountId, conversationId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var isLoadingOlder by remember { mutableStateOf(false) }
    var hasMoreHistory by remember { mutableStateOf(true) }
    var syncError by remember { mutableStateOf<String?>(null) }
    var readCursors by remember(accountId, conversationId) {
        mutableStateOf<Map<String, Long?>>(emptyMap())
    }

    suspend fun refreshReadCursors() {
        readCursors = directoryRepository.fetchConversationReadCursors(accountId, conversationId)
    }

    LaunchedEffect(accountId, conversationId) {
        val realtimeReady = CompletableDeferred<Unit>()
        launch {
            try {
                MessageRealtimeListener(client).observeConversation(
                    conversationId = conversationId,
                    onSubscribed = { realtimeReady.complete(Unit) },
                    onReadCursorChanged = { refreshReadCursors() }
                ) { action ->
                    syncRepository.acceptRealtimeInsert(accountId, conversationId, action.record)
                    // The conversation is foregrounded, so incoming events are immediately read.
                    runCatching {
                        directoryRepository.markConversationRead(accountId, conversationId)
                        refreshReadCursors()
                    }.onFailure { error ->
                        syncError = error.message ?: "Unable to update the read receipt."
                    }
                }
            } catch (error: Exception) {
                if (!realtimeReady.isCompleted) realtimeReady.completeExceptionally(error)
                syncError = error.message ?: "Realtime disconnected. Message history will be reconciled when it reconnects."
            }
        }

        try {
            // Wait until the server confirms the subscription before taking the history snapshot.
            withTimeout(15_000) { realtimeReady.await() }
            val count = syncRepository.syncHistory(accountId, conversationId)
            hasMoreHistory = count >= 50
            directoryRepository.markConversationRead(accountId, conversationId)
            refreshReadCursors()
            MessageWorkScheduler.enqueueOutbox(context)
        } catch (error: Exception) {
            syncError = error.message ?: "Unable to refresh message history. Local messages remain available."
        }
    }

    // Supabase Realtime reconnects its socket automatically. Every CONNECTED
    // transition triggers a database reconciliation to recover missed events.
    LaunchedEffect(accountId, conversationId) {
        client.realtime.status.collect { status ->
            if (status.name == "CONNECTED") {
                try {
                    syncRepository.syncHistory(accountId, conversationId)
                    directoryRepository.markConversationRead(accountId, conversationId)
                    refreshReadCursors()
                    syncError = null
                    MessageWorkScheduler.enqueueOutbox(context)
                } catch (error: Exception) {
                    syncError = error.message ?: "Reconnect reconciliation failed."
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            TextButton(onClick = onBack) { Text("Back to chats") }
            Text("TapChat", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 8.dp, top = 12.dp))
        }
        syncError?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        if (hasMoreHistory && messages.isNotEmpty()) {
            TextButton(
                enabled = !isLoadingOlder,
                onClick = {
                    val cursor = messages.firstOrNull()
                    if (cursor != null) {
                        scope.launch {
                            isLoadingOlder = true
                            try {
                                val count = syncRepository.syncHistory(
                                    accountId = accountId,
                                    conversationId = conversationId,
                                    before = cursor.createdAt,
                                    beforeId = cursor.id
                                )
                                hasMoreHistory = count >= 50
                            } catch (error: Exception) {
                                syncError = error.message ?: "Unable to load older messages."
                            } finally {
                                isLoadingOlder = false
                            }
                        }
                    }
                }
            ) {
                Text(if (isLoadingOlder) "Loading…" else "Load older messages")
            }
        }
        if (messages.isEmpty()) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text("No messages yet. Send the first message.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                reverseLayout = false
            ) {
                items(messages, key = { it.id }) { item ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(
                            if (item.senderId == accountId) "You" else "Other participant",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(item.body, style = MaterialTheme.typography.bodyLarge)
                        if (item.senderId == accountId) {
                            if (item.syncState != "SENT") {
                                Text("Waiting to send", style = MaterialTheme.typography.labelSmall)
                            } else if (readCursors.isNotEmpty()) {
                                val readByCount = readCursors.values.count { readAt ->
                                    readAt != null && readAt >= item.createdAt
                                }
                                val receipt = when {
                                    readByCount == readCursors.size -> "Read"
                                    readByCount > 0 -> "Read by $readByCount"
                                    else -> "Sent"
                                }
                                Text(receipt, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                label = { Text("Message") },
                maxLines = 4
            )
            Button(
                onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty() && !isSending) {
                        scope.launch {
                            isSending = true
                            try {
                                LocalMessageRepository(dao).queueOutgoingMessage(
                                    accountId = accountId,
                                    conversationId = conversationId,
                                    senderId = accountId,
                                    body = text
                                )
                                draft = ""
                                MessageWorkScheduler.enqueueOutbox(context)
                            } catch (error: Exception) {
                                syncError = error.message ?: "Message could not be queued locally."
                            } finally {
                                isSending = false
                            }
                        }
                    }
                },
                enabled = draft.isNotBlank() && !isSending,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp)
            ) {
                Text(if (isSending) "…" else "Send")
            }
        }
    }
}