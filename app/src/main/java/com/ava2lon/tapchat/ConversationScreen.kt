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
import com.ava2lon.tapchat.data.remote.MessageRealtimeListener
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import kotlinx.coroutines.launch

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
    val messages by dao.observeMessages(accountId, conversationId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var isLoadingOlder by remember { mutableStateOf(false) }
    var hasMoreHistory by remember { mutableStateOf(true) }
    var syncError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, conversationId) {
        try {
            // Subscribe first, then reconcile history so inserts during the fetch are not missed.
            launch {
                try {
                    MessageRealtimeListener(client).observeConversation(conversationId) { action ->
                        syncRepository.acceptRealtimeInsert(accountId, action.record)
                    }
                } catch (error: Exception) {
                    syncError = error.message ?: "Realtime disconnected. Message history will be reconciled on refresh."
                }
            }
            val count = syncRepository.syncHistory(accountId, conversationId)
            hasMoreHistory = count >= 50
            MessageWorkScheduler.enqueueOutbox(context)
        } catch (error: Exception) {
            syncError = error.message ?: "Unable to refresh message history. Local messages remain available."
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
                    val cursor = messages.firstOrNull()?.createdAt
                    if (cursor != null) {
                        scope.launch {
                            isLoadingOlder = true
                            try {
                                val count = syncRepository.syncHistory(
                                    accountId = accountId,
                                    conversationId = conversationId,
                                    before = cursor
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
                        if (item.senderId == accountId && item.syncState != "SENT") {
                            Text("Waiting to send", style = MaterialTheme.typography.labelSmall)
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