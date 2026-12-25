package com.ava2lon.tapchat.feature.chats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Fill
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.icons.filled.Add
import androidx.compose.material3.icons.filled.Search
import androidx.compose.material3.icons.filled.Camera
import androidx.compose.material3.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ava2lon.tapchat.design.avatars.TapChatAvatarSize
import com.ava2lon.tapchat.design.badges.UnreadBadge
import com.ava2lon.tapchat.design.listitems.ChatListItem
import com.ava2lon.tapchat.R

@Composable
fun ChatsScreenContent(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val viewModel = hiltViewModel<ChatsViewModel>()
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentPadding = contentPadding,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.onNewChat() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(imageVector = Add, contentDescription = "New chat")
            }
        },
        topBar = {
            TopAppBar(
                title = { Text(text = "TapChat") },
                actions = {
                    IconButton(onClick = {}) {
                        Icon(imageVector = Search, contentDescription = "Search")
                    }
                    IconButton(onClick = {}) {
                        Icon(
                            imageVector = Camera,
                            contentDescription = "Camera"
                        )
                    }
                    IconButton(onClick = {}) {
                        Icon(
                            imageVector = MoreVert,
                            contentDescription = "More options"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            TextField(
                value = uiState.query,
                onValueChange = { viewModel.onSearch(it) },
                label = { Text(text = "Search chats") },
                leadingIcon = { Icon(imageVector = Search, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(bottom = 16.dp),
                colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )

            if (uiState.isLoading && uiState.conversations.isEmpty()) {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else if (uiState.conversations.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalArrangement = androidx.compose.foundation.layout.VerticalArrangement.Center
                ) {
                    Text(text = "No chats yet", style = MaterialTheme.typography.titleLarge)
                    Text(text = "Start a new conversation", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items = uiState.conversations, key = { it.conversationId.toString() }) { conversation ->
                        ChatListItem(
                            conversation = conversation,
                            onClick = { /* open conversation - Phase 2 */ },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
