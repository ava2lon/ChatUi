package com.ava2lon.tapchat.feature.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ava2lon.tapchat.design.listitems.ChatListItem

@Composable
fun ChatsScreenContent(modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<ChatsViewModel>()
    val uiState by viewModel.uiState.collectAsState()
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = uiState.query,
            onValueChange = viewModel::onSearch,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            label = { Text("Search chats") },
            singleLine = true
        )
        when {
            uiState.isLoading -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) { CircularProgressIndicator() }
            uiState.errorMessage != null -> Text(
                text = uiState.errorMessage ?: "Unable to load chats",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp)
            )
            uiState.conversations.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No chats yet", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Your conversations will appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(uiState.conversations, key = { it.conversationId.toString() }) { conversation ->
                    ChatListItem(
                        conversation = conversation,
                        onClick = { /* Conversation detail is a Phase 2 feature. */ },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
