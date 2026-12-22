package com.ava2lon.tapchat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.remote.StatusDto
import com.ava2lon.tapchat.data.remote.StatusRepository
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.launch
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
    val repository = remember(client) { StatusRepository(client) }
    val scope = rememberCoroutineScope()
    var statuses by remember { mutableStateOf<List<StatusDto>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var publishing by remember { mutableStateOf(false) }
    var expandedStatusId by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            try {
                statuses = repository.listActiveStatuses()
            } catch (error: Exception) {
                onMessage(error.message ?: "Could not load status updates.")
            } finally {
                loading = false
            }
        }
    }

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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Button(
                enabled = draft.isNotBlank() && !publishing,
                onClick = {
                    scope.launch {
                        publishing = true
                        try {
                            repository.publishTextStatus(draft)
                            draft = ""
                            onMessage("Status published.")
                            refresh()
                        } catch (error: Exception) {
                            onMessage(error.message ?: "Could not publish status.")
                        } finally {
                            publishing = false
                        }
                    }
                }
            ) { Text(if (publishing) "Publishing…" else "Share") }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Recent updates", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { refresh() }, enabled = !loading) { Text("Refresh") }
        }
        if (loading && statuses.isEmpty()) {
            Text("Loading status updates…")
        } else if (statuses.isEmpty()) {
            Text("No active status updates yet.")
        } else {
            LazyColumn {
                items(statuses, key = { it.id }) { status ->
                    val isMine = status.userId == accountId
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    if (isMine) "You" else "User ${status.userId.take(8)}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    formatStatusTime(status.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                status.contentText ?: "Media status",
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
                            if (status.mediaType != "text") {
                                Text(
                                    "Media status support is being added.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                if (isMine) {
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.deleteStatus(status.id)
                                                statuses = statuses.filterNot { it.id == status.id }
                                                onMessage("Status deleted.")
                                            } catch (error: Exception) {
                                                onMessage(error.message ?: "Could not delete status.")
                                            }
                                        }
                                    }) { Text("Delete") }
                                } else {
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.recordView(status.id)
                                                expandedStatusId = status.id
                                                onMessage("Status marked as viewed.")
                                            } catch (error: Exception) {
                                                // A duplicate view is expected when a status was already viewed.
                                                expandedStatusId = status.id
                                            }
                                        }
                                    }) { Text(if (expandedStatusId == status.id) "Viewed" else "Mark viewed") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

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
