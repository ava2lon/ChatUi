package com.ava2lon.tapchat


import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.ava2lon.tapchat.data.local.LocalAttachmentRepository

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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.local.ChatDao
import com.ava2lon.tapchat.data.local.LocalMessageRepository
import com.ava2lon.tapchat.data.local.MessageWorkScheduler
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.GroupMemberDto
import com.ava2lon.tapchat.data.remote.GroupRepository
import com.ava2lon.tapchat.data.remote.ProfileDto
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
    var isAttaching by remember { mutableStateOf(false) }
    var isLoadingOlder by remember { mutableStateOf(false) }
    var hasMoreHistory by remember { mutableStateOf(true) }
    var syncError by remember { mutableStateOf<String?>(null) }
    var readCursors by remember(accountId, conversationId) {
        mutableStateOf<Map<String, Long?>>(emptyMap())
    }
    var conversationKind by remember(accountId, conversationId) { mutableStateOf("direct") }
    var showGroupDetails by remember(accountId, conversationId) { mutableStateOf(false) }
    var groupMembers by remember(accountId, conversationId) { mutableStateOf<List<GroupMemberDto>>(emptyList()) }
    var groupTitle by remember(accountId, conversationId) { mutableStateOf("") }
    var isGroupLoading by remember { mutableStateOf(false) }
    var groupSearchQuery by remember { mutableStateOf("") }
    var groupSearchResults by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var isGroupSearching by remember { mutableStateOf(false) }
    var isGroupSaving by remember { mutableStateOf(false) }
    val groupRepository = remember(client) { GroupRepository(client) }
    val isGroupAdmin = groupMembers.firstOrNull { it.userId == accountId }?.role == "admin"

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isAttaching = true
                try {
                    val resolver = context.contentResolver
                    val metadata = resolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                            (if (nameIndex >= 0) cursor.getString(nameIndex) else null) to
                                (if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null)
                        } else null
                    }
                    val mimeType = resolver.getType(uri)
                        ?: throw IllegalArgumentException("The selected file has no supported MIME type.")
                    val input = resolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to read the selected file.")
                    LocalAttachmentRepository(dao).queueFromStream(
                        context = context,
                        accountId = accountId,
                        conversationId = conversationId,
                        senderId = accountId,
                        displayName = metadata?.first ?: "attachment",
                        mimeType = mimeType,
                        input = input,
                        declaredSize = metadata?.second,
                        caption = draft
                    )
                    draft = ""
                    syncError = null
                } catch (error: Exception) {
                    syncError = error.message ?: "Attachment could not be queued."
                } finally {
                    isAttaching = false
                }
            }
        }
    }

    suspend fun refreshReadCursors() {
        readCursors = directoryRepository.fetchConversationReadCursors(accountId, conversationId)
    }

    suspend fun refreshGroupMembers() {
        groupMembers = groupRepository.listMembers(conversationId)
        groupTitle = dao.getConversation(accountId, conversationId)?.title.orEmpty()
    }

    LaunchedEffect(accountId, conversationId) {
        dao.getConversation(accountId, conversationId)?.let { conversation ->
            conversationKind = conversation.kind
            groupTitle = conversation.title.orEmpty()
        }
    }

    LaunchedEffect(showGroupDetails, accountId, conversationId, conversationKind) {
        if (showGroupDetails && conversationKind == "group") {
            isGroupLoading = true
            try { refreshGroupMembers(); syncError = null }
            catch (error: Exception) { syncError = error.message ?: "Unable to load group details." }
            finally { isGroupLoading = false }
        }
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
            if (conversationKind == "group") {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showGroupDetails = !showGroupDetails }) {
                    Text(if (showGroupDetails) "Messages" else "Group info")
                }
            }
        }
        syncError?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        if (showGroupDetails && conversationKind == "group") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Group details", style = MaterialTheme.typography.titleLarge)
                Text(groupMembers.size.toString() + "/500 members", style = MaterialTheme.typography.labelMedium)
            }
            if (isGroupLoading) {
                Text("Loading group…")
            } else {
                if (isGroupAdmin) {
                    OutlinedTextField(value = groupTitle, onValueChange = { groupTitle = it.take(80) },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Group name") }, singleLine = true)
                    Button(enabled = groupTitle.isNotBlank() && !isGroupSaving, onClick = {
                        scope.launch {
                            isGroupSaving = true
                            try {
                                groupRepository.updateTitle(conversationId, groupTitle)
                                directoryRepository.refreshConversations(accountId)
                                refreshGroupMembers()
                                syncError = null
                            } catch (error: Exception) { syncError = error.message ?: "Could not update group name." }
                            finally { isGroupSaving = false }
                        }
                    }) { Text(if (isGroupSaving) "Saving…" else "Save group name") }

                    Text("Add members", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth()) {
                        OutlinedTextField(value = groupSearchQuery, onValueChange = { groupSearchQuery = it },
                            modifier = Modifier.weight(1f), label = { Text("Search people") }, singleLine = true)
                        Button(enabled = groupSearchQuery.trim().length >= 2 && !isGroupSearching, onClick = {
                            scope.launch {
                                isGroupSearching = true
                                try {
                                    groupSearchResults = directoryRepository.searchProfiles(groupSearchQuery)
                                        .filter { candidate -> groupMembers.none { it.userId == candidate.id } }
                                    if (groupSearchResults.isEmpty()) syncError = "No new matching users found."
                                } catch (error: Exception) { syncError = error.message ?: "User search failed." }
                                finally { isGroupSearching = false }
                            }
                        }, modifier = Modifier.padding(start = 6.dp, top = 8.dp)) {
                            Text(if (isGroupSearching) "…" else "Search")
                        }
                    }
                    if (groupSearchResults.isNotEmpty()) {
                        LazyColumn(Modifier.height(130.dp)) {
                            items(groupSearchResults, key = { it.id }) { profile ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                        Text(profile.displayName, fontWeight = FontWeight.SemiBold)
                                        profile.username?.let { Text("@$it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                    TextButton(enabled = !isGroupSaving, onClick = {
                                        scope.launch {
                                            isGroupSaving = true
                                            try {
                                                groupRepository.addMembers(conversationId, listOf(profile.id))
                                                groupSearchResults = groupSearchResults.filterNot { it.id == profile.id }
                                                refreshGroupMembers()
                                                syncError = null
                                            } catch (error: Exception) { syncError = error.message ?: "Could not add this member." }
                                            finally { isGroupSaving = false }
                                        }
                                    }) { Text("Add") }
                                }
                            }
                        }
                    }
                }
                Text("Members", style = MaterialTheme.typography.titleMedium)
                LazyColumn(Modifier.weight(1f)) {
                    items(groupMembers, key = { it.userId }) { member ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f).padding(vertical = 7.dp)) {
                                Text(member.displayName.ifBlank { member.username ?: "TapChat user" }, fontWeight = FontWeight.SemiBold)
                                Text((if (member.userId == accountId) "You · " else "") +
                                    (member.username?.let { "@$it · " } ?: "") +
                                    member.role.replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isGroupAdmin && member.userId != accountId) {
                                Column {
                                    TextButton(enabled = !isGroupSaving, onClick = {
                                        scope.launch {
                                            isGroupSaving = true
                                            try {
                                                groupRepository.setMemberRole(
                                                    conversationId, member.userId,
                                                    if (member.role == "admin") "member" else "admin"
                                                )
                                                refreshGroupMembers()
                                                syncError = null
                                            } catch (error: Exception) {
                                                syncError = error.message ?: "Could not update member role."
                                            } finally { isGroupSaving = false }
                                        }
                                    }) { Text(if (member.role == "admin") "Demote" else "Make admin") }
                                    if (member.role != "admin") {
                                        TextButton(enabled = !isGroupSaving, onClick = {
                                            scope.launch {
                                                isGroupSaving = true
                                                try {
                                                    groupRepository.removeMember(conversationId, member.userId)
                                                    refreshGroupMembers()
                                                    syncError = null
                                                } catch (error: Exception) {
                                                    syncError = error.message ?: "Could not remove this member."
                                                } finally { isGroupSaving = false }
                                            }
                                        }) { Text("Remove") }
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(enabled = !isGroupSaving, onClick = {
                    scope.launch {
                        isGroupSaving = true
                        try { groupRepository.removeMember(conversationId, accountId); onBack() }
                        catch (error: Exception) { syncError = error.message ?: "Could not leave this group." }
                        finally { isGroupSaving = false }
                    }
                }) { Text("Leave group") }
            }
        } else {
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
                        if (item.messageType == "text") {
                            Text(item.body, style = MaterialTheme.typography.bodyLarge)
                        } else {
                            Text(
                                "${item.messageType.replaceFirstChar { it.uppercase() }} · ${item.fileName ?: item.body}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (item.body.isNotBlank() && item.body != item.fileName) {
                                Text(item.body, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                when (item.attachmentState) {
                                    "PENDING" -> "Attachment queued · waiting for network"
                                    "UPLOADING" -> "Uploading attachment · ${item.uploadProgress}%"
                                    "CANCEL_REQUESTED" -> "Cancelling upload…"
                                    "PAUSED" -> "Upload paused"
                                    "SENT" -> "Attachment sent"
                                    "FAILED" -> "Attachment upload failed"
                                    else -> item.syncState.lowercase().replaceFirstChar { it.uppercase() }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.attachmentState == "FAILED") MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.storagePath != null && item.attachmentState == "SENT") {
                                AttachmentContent(
                                    message = item,
                                    client = client,
                                    onError = { syncError = it }
                                )
                            } else if (item.localAttachmentPath != null) {
                                AttachmentContent(
                                    message = item,
                                    client = client,
                                    onError = { syncError = it }
                                )
                            }
                            if (item.attachmentState == "UPLOADING") {
                                val progress = item.uploadProgress.coerceIn(0, 100)
                                LinearProgressIndicator(
                                    progress = { progress / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    if (progress >= 100) "Finishing attachment…" else "Uploading $progress%",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (item.attachmentState == "UPLOADING" &&
                                item.uploadProgress < 100 &&
                                item.syncState != "CANCEL_REQUESTED"
                            ) {
                                TextButton(onClick = {
                                    scope.launch {
                                        dao.requestAttachmentCancel(accountId, item.id)
                                    }
                                }) { Text("Cancel upload") }
                            }
                            if (item.syncState == "CANCEL_REQUESTED") {
                                Text("Cancelling upload…", style = MaterialTheme.typography.labelSmall)
                            }
                            if (item.attachmentState == "PAUSED") {
                                TextButton(onClick = {
                                    scope.launch {
                                        try {
                                            dao.updateAttachmentState(accountId, item.id, "ATTACHMENT_PENDING", "PENDING")
                                            MessageWorkScheduler.enqueueAttachmentOutbox(context)
                                            syncError = null
                                        } catch (error: Exception) {
                                            syncError = error.message ?: "Unable to resume this attachment."
                                        }
                                    }
                                }) { Text("Resume upload") }
                            }
                            if (item.attachmentState == "FAILED") {
                                TextButton(onClick = {
                                    scope.launch {
                                        try {
                                            dao.updateAttachmentState(accountId, item.id, "ATTACHMENT_PENDING", "PENDING")
                                            MessageWorkScheduler.enqueueAttachmentOutbox(context)
                                            syncError = null
                                        } catch (error: Exception) {
                                            syncError = error.message ?: "Unable to retry this attachment."
                                        }
                                    }
                                }) { Text("Retry upload") }
                            }
                        }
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                label = { Text("Message or attachment caption") },
                maxLines = 4
            )
            Column {
                TextButton(
                    enabled = !isAttaching && !isSending,
                    onClick = { attachmentPicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.padding(start = 4.dp)
                ) { Text(if (isAttaching) "…" else "Attach") }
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
                    enabled = draft.isNotBlank() && !isSending && !isAttaching,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                ) {
                    Text(if (isSending) "…" else "Send")
                }
            }
        }
        }
    }
}