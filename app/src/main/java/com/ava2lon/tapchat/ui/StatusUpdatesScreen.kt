package com.ava2lon.tapchat.ui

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

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.data.remote.StatusDto
import com.ava2lon.tapchat.data.remote.StatusRepository
import com.ava2lon.tapchat.data.remote.StatusViewerReceiptDto
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun StatusUpdatesScreen(
    client: SupabaseClient,
    accountId: String,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(client) { StatusRepository(client) }
    val scope = rememberCoroutineScope()
    var statuses by remember { mutableStateOf<List<StatusDto>>(emptyList()) }
    var statusAuthors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var mediaUrls by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var draft by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var publishing by remember { mutableStateOf(false) }
    var expandedStatusId by remember { mutableStateOf<String?>(null) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var receiptsForStatus by remember { mutableStateOf<String?>(null) }
    var statusViewers by remember { mutableStateOf<List<StatusViewerReceiptDto>>(emptyList()) }
    var loadingViewers by remember { mutableStateOf(false) }
    var audienceDialogOpen by remember { mutableStateOf(false) }
    var statusAudience by remember { mutableStateOf("everyone") }
    var recipientSearch by remember { mutableStateOf("") }
    var recipientResults by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var selectedRecipients by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var searchingRecipients by remember { mutableStateOf(false) }
    var mutedProfiles by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var mutedDialogOpen by remember { mutableStateOf(false) }
    var interactionStatus by remember { mutableStateOf<StatusDto?>(null) }
    var replyDraft by remember { mutableStateOf("") }
    var statusReplies by remember { mutableStateOf<List<com.ava2lon.tapchat.data.remote.StatusReplyDto>>(emptyList()) }
    var statusReplyAuthors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var statusReactions by remember { mutableStateOf<List<com.ava2lon.tapchat.data.remote.StatusReactionDto>>(emptyList()) }
    var loadingInteraction by remember { mutableStateOf(false) }
    var pendingDeleteStatus by remember { mutableStateOf<StatusDto?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            try {
                val loaded = repository.listActiveStatuses()
                statuses = loaded
                statusAuthors = repository.listStatusAuthors(loaded)
                mutedProfiles = repository.listMutedStatusUsers()
                mediaUrls = loaded.mapNotNull { status ->
                    status.mediaPath?.let { path ->
                        runCatching { status.id to repository.createMediaUrl(path) }.getOrNull()
                    }
                }.toMap()
            } catch (error: Exception) {
                onMessage(error.message ?: "Could not load status updates.")
            } finally {
                loading = false
            }
        }
    }

    fun uploadSelectedMedia(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            publishing = true
            try {
                val mimeType = context.contentResolver.getType(uri)
                    ?: throw IllegalArgumentException("The selected file has no recognised media type.")
                require(mimeType in SUPPORTED_STATUS_MIME_TYPES) {
                    "Choose a JPEG, PNG, WebP, GIF, MP4, MOV or WebM file."
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use {
                    readStatusMedia(it, StatusRepository.MAX_MEDIA_BYTES)
                } ?: throw IllegalStateException("Unable to read the selected media.")
                repository.publishMediaStatus(
                    bytes = bytes,
                    mimeType = mimeType,
                    caption = draft,
                    audience = statusAudience,
                    recipientIds = selectedRecipients.map { it.id }
                )
                draft = ""
                onMessage("Media status published.")
                refresh()
            } catch (error: Exception) {
                onMessage(error.message ?: "Could not publish media status.")
            } finally {
                publishing = false
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uploadSelectedMedia(uri) }
    )

    LaunchedEffect(accountId) {
        if (accountId.isNotBlank()) refresh()
    }

    Column(modifier = modifier) {
        Text("My status", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it.take(700) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("What's on your mind?") },
            supportingText = { Text("${draft.length}/700 · visible for 24 hours") },
            minLines = 2,
            maxLines = 4
        )
        TextButton(
            onClick = { audienceDialogOpen = true },
            enabled = !publishing
        ) {
            Text(if (statusAudience == "everyone") "Audience: Everyone" else "Audience: Selected people (${selectedRecipients.size})")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                enabled = draft.isNotBlank() && !publishing && (statusAudience == "everyone" || selectedRecipients.isNotEmpty()),
                onClick = {
                    scope.launch {
                        publishing = true
                        try {
                            repository.publishTextStatus(
                                text = draft,
                                audience = statusAudience,
                                recipientIds = selectedRecipients.map { it.id }
                            )
                            draft = ""
                            onMessage("Status published.")
                            refresh()
                        } catch (error: Exception) {
                            onMessage(error.message ?: "Could not publish status.")
                        } finally {
                            publishing = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Text status") }
            TextButton(
                enabled = !publishing && (statusAudience == "everyone" || selectedRecipients.isNotEmpty()),
                onClick = { mediaPicker.launch(arrayOf("image/*")) }
            ) { Text("Image") }
            TextButton(
                enabled = !publishing && (statusAudience == "everyone" || selectedRecipients.isNotEmpty()),
                onClick = { mediaPicker.launch(arrayOf("video/*")) }
            ) { Text("Video") }
        }
        if (publishing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text("Publishing media…", style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Recent updates", style = MaterialTheme.typography.titleMedium)
            Row {
                TextButton(onClick = { mutedDialogOpen = true }) { Text("Muted (${mutedProfiles.size})") }
                TextButton(onClick = { refresh() }, enabled = !loading) { Text("Refresh") }
            }
        }
        if (loading && statuses.isEmpty()) {
            Text("Loading status updates…")
        } else if (statuses.isEmpty()) {
            Text("No active status updates yet.")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(statuses, key = { it.id }) { status ->
                    val isMine = status.userId == accountId
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .clickable { viewerIndex = statuses.indexOf(status) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    if (isMine) "You" else statusAuthors[status.userId] ?: "TapChat user",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    formatStatusTime(status.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (status.mediaType == "text") {
                                Text(
                                    status.contentText.orEmpty(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            parseStatusColor(status.backgroundColor),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .padding(14.dp),
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            } else {
                                val mediaUrl = mediaUrls[status.id]
                                if (mediaUrl == null) {
                                    Text("Loading private media…")
                                } else {
                                    StatusMediaPreview(
                                        mediaType = status.mediaType,
                                        mediaUrl = mediaUrl
                                    )
                                }
                                if (!status.contentText.isNullOrBlank()) {
                                    Text(status.contentText, modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.End,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isMine) {
                                    TextButton(
                                        enabled = !loadingViewers,
                                        onClick = {
                                            scope.launch {
                                                loadingViewers = true
                                                receiptsForStatus = status.id
                                                try {
                                                    statusViewers = repository.listStatusViewers(status.id)
                                                } catch (error: Exception) {
                                                    receiptsForStatus = null
                                                    onMessage(error.message ?: "Could not load status viewers.")
                                                } finally {
                                                    loadingViewers = false
                                                }
                                            }
                                        }
                                    ) { Text("Views") }
                                    TextButton(onClick = { pendingDeleteStatus = status }) { Text("Delete") }
                                } else {
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.recordView(status.id)
                                                expandedStatusId = status.id
                                                onMessage("Status marked as viewed.")
                                            } catch (_: Exception) {
                                                expandedStatusId = status.id
                                            }
                                        }
                                    }) { Text(if (expandedStatusId == status.id) "Viewed" else "Mark viewed") }
                                    TextButton(onClick = {
                                        interactionStatus = status
                                        replyDraft = ""
                                        scope.launch {
                                            loadingInteraction = true
                                            try {
                                                statusReplies = repository.listStatusReplies(status.id)
                                                statusReactions = repository.listStatusReactions(status.id)
                                            } catch (error: Exception) {
                                                onMessage(error.message ?: "Could not load status interactions.")
                                            } finally {
                                                loadingInteraction = false
                                            }
                                        }
                                    }) { Text("Reply / React") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.muteStatusUser(status.userId)
                                                mutedProfiles = repository.listMutedStatusUsers()
                                                refresh()
                                                onMessage("Status updates muted.")
                                            } catch (error: Exception) {
                                                onMessage(error.message ?: "Could not mute status updates.")
                                            }
                                        }
                                    }) { Text("Mute") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pendingDeleteStatus?.let { statusToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteStatus = null },
            title = { Text("Delete status?") },
            text = { Text("This status will be removed for everyone who can view it. This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            repository.deleteStatus(statusToDelete.id)
                            statuses = statuses.filterNot { it.id == statusToDelete.id }
                            mediaUrls = mediaUrls - statusToDelete.id
                            pendingDeleteStatus = null
                            onMessage("Status deleted.")
                        } catch (error: Exception) {
                            onMessage(error.message ?: "Could not delete status.")
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteStatus = null }) { Text("Cancel") }
            }
        )
    }
    if (mutedDialogOpen) {
        AlertDialog(
            onDismissRequest = { mutedDialogOpen = false },
            title = { Text("Muted status updates") },
            text = {
                if (mutedProfiles.isEmpty()) {
                    Text("You have not muted anyone.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(mutedProfiles, key = { it.id }) { profile ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(profile.displayName)
                                    profile.username?.let {
                                        Text("@$it", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                TextButton(onClick = {
                                    scope.launch {
                                        try {
                                            repository.unmuteStatusUser(profile.id)
                                            mutedProfiles = mutedProfiles.filterNot { it.id == profile.id }
                                            refresh()
                                            onMessage("Status updates unmuted.")
                                        } catch (error: Exception) {
                                            onMessage(error.message ?: "Could not unmute status updates.")
                                        }
                                    }
                                }) { Text("Unmute") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mutedDialogOpen = false }) { Text("Close") }
            }
        )
    }
    interactionStatus?.let { selectedStatus ->
        AlertDialog(
            onDismissRequest = { interactionStatus = null },
            title = { Text("Reply to status") },
            text = {
                Column(modifier = Modifier.heightIn(max = 440.dp)) {
                    if (loadingInteraction) CircularProgressIndicator()
                    Text("React")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("❤️", "😂", "😮", "😢", "👏", "🔥", "👍", "🙏").forEach { emoji ->
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        val ownReaction = statusReactions.firstOrNull { it.userId == accountId }
                                        if (ownReaction?.emoji == emoji) {
                                            repository.removeStatusReaction(selectedStatus.id)
                                            onMessage("Reaction removed.")
                                        } else {
                                            repository.setStatusReaction(selectedStatus.id, emoji)
                                            onMessage("Reaction sent.")
                                        }
                                        statusReactions = repository.listStatusReactions(selectedStatus.id)
                                    } catch (error: Exception) {
                                        onMessage(error.message ?: "Could not send reaction.")
                                    }
                                }
                            }) { Text(emoji) }
                        }
                    }
                    if (statusReactions.isNotEmpty()) {
                        Text(statusReactions.groupingBy { it.emoji }.eachCount().entries.joinToString("  ") { entry -> "${entry.key} ${entry.value}" }, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Replies", style = MaterialTheme.typography.titleSmall)
                    if (statusReplies.isEmpty()) Text("No replies yet.")
                    else LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                        items(statusReplies, key = { it.id }) { reply ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(if (reply.senderId == accountId) "You" else statusReplyAuthors[reply.senderId] ?: "TapChat user", style = MaterialTheme.typography.labelSmall)
                                Text(reply.content)
                                Text(formatStatusTime(reply.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    OutlinedTextField(value = replyDraft, onValueChange = { replyDraft = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("Write a private reply") }, minLines = 2, maxLines = 4)
                }
            },
            confirmButton = {
                TextButton(enabled = replyDraft.isNotBlank() && !loadingInteraction, onClick = {
                    scope.launch {
                        loadingInteraction = true
                        try {
                            repository.sendStatusReply(selectedStatus.id, replyDraft)
                            replyDraft = ""
                            statusReplies = repository.listStatusReplies(selectedStatus.id)
                                        statusReplyAuthors = repository.listStatusReplyAuthors(statusReplies)
                            onMessage("Status reply sent.")
                        } catch (error: Exception) {
                            onMessage(error.message ?: "Could not send status reply.")
                        } finally {
                            loadingInteraction = false
                        }
                    }
                }) { Text("Send reply") }
            },
            dismissButton = { TextButton(onClick = { interactionStatus = null }) { Text("Close") } }
        )
    }
    if (audienceDialogOpen) {
        AlertDialog(
            onDismissRequest = { audienceDialogOpen = false },
            title = { Text("Status audience") },
            text = {
                Column(modifier = Modifier.heightIn(max = 440.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = statusAudience == "everyone",
                            onClick = { statusAudience = "everyone" }
                        )
                        Text("Everyone")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = statusAudience == "selected",
                            onClick = { statusAudience = "selected" }
                        )
                        Text("Selected people")
                    }
                    if (statusAudience == "selected") {
                        Text(
                            "Only people selected below can view this status and its media.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = recipientSearch,
                            onValueChange = { recipientSearch = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Search TapChat users") },
                            singleLine = true
                        )
                        TextButton(
                            enabled = recipientSearch.trim().length >= 2 && !searchingRecipients,
                            onClick = {
                                scope.launch {
                                    searchingRecipients = true
                                    try {
                                        recipientResults = repository.searchProfiles(recipientSearch)
                                    } catch (error: Exception) {
                                        onMessage(error.message ?: "Could not search users.")
                                    } finally {
                                        searchingRecipients = false
                                    }
                                }
                            }
                        ) { Text(if (searchingRecipients) "Searching…" else "Search") }
                        if (recipientResults.isEmpty()) {
                            Text("Search by name or username (at least 2 characters).")
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                                items(recipientResults, key = { it.id }) { profile ->
                                    val checked = selectedRecipients.any { it.id == profile.id }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { selected ->
                                                selectedRecipients = if (selected) {
                                                    (selectedRecipients + profile).distinctBy { it.id }
                                                } else {
                                                    selectedRecipients.filterNot { it.id == profile.id }
                                                }
                                            }
                                        )
                                        Column {
                                            Text(profile.displayName)
                                            profile.username?.let {
                                                Text("@$it", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            "${selectedRecipients.size} selected",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = statusAudience == "everyone" || selectedRecipients.isNotEmpty(),
                    onClick = { audienceDialogOpen = false }
                ) { Text("Done") }
            }
        )
    }
    receiptsForStatus?.let { statusId ->
        AlertDialog(
            onDismissRequest = { receiptsForStatus = null },
            title = { Text("Status viewers") },
            text = {
                Column(modifier = Modifier.heightIn(max = 360.dp)) {
                    when {
                        loadingViewers -> CircularProgressIndicator()
                        statusViewers.isEmpty() -> Text("No one has viewed this status yet.")
                        else -> LazyColumn {
                            items(statusViewers, key = { it.viewerId }) { viewer ->
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                    Text(viewer.displayName, style = MaterialTheme.typography.bodyLarge)
                                    viewer.username?.let { Text("@$it", style = MaterialTheme.typography.bodySmall) }
                                    Text(
                                        "Viewed ${formatStatusTime(viewer.viewedAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { receiptsForStatus = null }) { Text("Close") }
            }
        )
    }
    viewerIndex?.let { index ->
        StatusViewerDialog(
            statuses = statuses,
            mediaUrls = mediaUrls,
            statusAuthors = statusAuthors,
            accountId = accountId,
            initialIndex = index,
            onDismiss = { viewerIndex = null },
            onViewed = { status ->
                if (status.userId != accountId && expandedStatusId != status.id) {
                    scope.launch {
                        runCatching { repository.recordView(status.id) }
                        expandedStatusId = status.id
                    }
                }
            }
        )
    }
}

@Composable
private fun StatusViewerDialog(
    statuses: List<StatusDto>,
    mediaUrls: Map<String, String>,
    statusAuthors: Map<String, String>,
    accountId: String,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onViewed: (StatusDto) -> Unit
) {
    var index by remember(initialIndex) { mutableStateOf(initialIndex.coerceIn(0, (statuses.size - 1).coerceAtLeast(0))) }
    var progress by remember(index) { mutableStateOf(0f) }
    var isPaused by remember(index) { mutableStateOf(false) }
    val status = statuses.getOrNull(index)

    LaunchedEffect(index, status?.id, isPaused) {
        if (status != null) {
            onViewed(status)
            val durationMs = if (status.mediaType == "video") 30_000L else 10_000L
            val started = System.currentTimeMillis() - (progress * durationMs).toLong()
            while (!isPaused && progress < 1f) {
                progress = ((System.currentTimeMillis() - started).toFloat() / durationMs).coerceIn(0f, 1f)
                if (progress >= 1f) break
                kotlinx.coroutines.delay(50)
            }
            if (!isPaused && progress >= 1f) {
                if (index < statuses.lastIndex) index++ else onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (status != null) {
            Column(
                modifier = Modifier.fillMaxSize().background(Color.Black).padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        statuses.forEachIndexed { itemIndex, _ ->
                            Box(
                                modifier = Modifier.weight(1f).height(16.dp)
                                    .clickable {
                                        index = itemIndex
                                        isPaused = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                LinearProgressIndicator(
                                    progress = {
                                        when {
                                            itemIndex < index -> 1f
                                            itemIndex == index -> progress
                                            else -> 0f
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                    color = Color.White,
                                    trackColor = Color.White.copy(alpha = 0.28f)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (status.userId == accountId) "You" else statusAuthors[status.userId] ?: "TapChat user",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                formatStatusTime(status.createdAt),
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f)
                        .pointerInput(index, statuses.size) {
                            detectTapGestures { offset ->
                                when {
                                    offset.x < size.width / 3f && index > 0 -> index--
                                    offset.x > size.width * 2f / 3f && index < statuses.lastIndex -> index++
                                    else -> isPaused = !isPaused
                                }
                            }
                        }
                        .pointerInput(index, statuses.size) {
                            var horizontalDrag = 0f
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { _, dragAmount ->
                                    horizontalDrag += dragAmount
                                },
                                onDragEnd = {
                                    when {
                                        horizontalDrag < -80f && index < statuses.lastIndex -> index++
                                        horizontalDrag > 80f && index > 0 -> index--
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when (status.mediaType) {
                        "text" -> Text(
                            status.contentText.orEmpty(),
                            modifier = Modifier.fillMaxWidth()
                                .background(parseStatusColor(status.backgroundColor), RoundedCornerShape(16.dp))
                                .padding(28.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        else -> {
                            val url = mediaUrls[status.id]
                            if (url == null) {
                                CircularProgressIndicator(color = Color.White)
                            } else {
                                StatusMediaPreview(
                                    status.mediaType,
                                    url,
                                    isPlaying = !isPaused,
                                    isFullscreen = true
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize()
                                .clickable(enabled = index > 0) { index-- }
                        )
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize()
                                .clickable {
                                    if (index < statuses.lastIndex) index++ else onDismiss()
                                }
                        )
                    }
                }
                Column {
                    if (!status.contentText.isNullOrBlank() && status.mediaType != "text") {
                        Text(status.contentText, color = Color.White, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            enabled = index > 0,
                            onClick = { index-- }
                        ) { Text("Previous", color = Color.White) }
                        TextButton(onClick = { isPaused = !isPaused }) {
                            Text(if (isPaused) "Resume" else "Pause", color = Color.White)
                        }
                        Text(
                            "${index + 1} / ${statuses.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                        TextButton(
                            enabled = index < statuses.lastIndex,
                            onClick = { index++ }
                        ) { Text("Next", color = Color.White) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMediaPreview(
    mediaType: String,
    mediaUrl: String,
    isPlaying: Boolean = true,
    isFullscreen: Boolean = false
) {
    val mediaModifier = if (isFullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
    if (mediaType == "image") {
        AsyncImage(
            model = mediaUrl,
            contentDescription = "Status image",
            modifier = if (isFullscreen) mediaModifier else mediaModifier.heightIn(max = 360.dp),
            contentScale = ContentScale.Fit
        )
    } else {
        val context = LocalContext.current
        val player = remember(mediaUrl) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(mediaUrl))
                playWhenReady = isPlaying
                prepare()
            }
        }
        LaunchedEffect(player, isPlaying) {
            player.playWhenReady = isPlaying
        }
        DisposableEffect(player) {
            onDispose { player.release() }
        }
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = !isFullscreen
                    setPlayer(player)
                }
            },
            update = { it.player = player },
            modifier = if (isFullscreen) mediaModifier else mediaModifier.height(220.dp)
        )
    }
}

private fun readStatusMedia(input: java.io.InputStream, maxBytes: Long): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= maxBytes) { "Status media cannot exceed 50 MB." }
        output.write(buffer, 0, count)
    }
    require(total > 0) { "The selected media file is empty." }
    return output.toByteArray()
}

private val SUPPORTED_STATUS_MIME_TYPES = setOf(
    "image/jpeg", "image/png", "image/webp", "image/gif",
    "video/mp4", "video/quicktime", "video/webm"
)

private fun parseStatusColor(value: String): Color {
    return runCatching {
        val normalized = value.removePrefix("#")
        val parsed = normalized.toLong(16)
        when (normalized.length) {
            6 -> Color(0xFF000000 or parsed)
            8 -> Color(parsed)
            else -> Color(0xFF075E54)
        }
    }.getOrDefault(Color(0xFF075E54))
}

private fun formatStatusTime(value: String): String {
    return runCatching {
        DateTimeFormatter.ofPattern("MMM d, HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(Instant.parse(value))
    }.getOrDefault(value)
}
