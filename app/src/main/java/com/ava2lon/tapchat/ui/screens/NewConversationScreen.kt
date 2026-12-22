package com.ava2lon.tapchat.ui.screens
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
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
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Directory search screen used to start a one-to-one conversation. Results are
 * fetched from Supabase via the directory RPC and shown with avatars.
 */
@Composable
fun NewConversationScreen(
    accountId: String,
    viewModel: ChatsViewModel,
    onConversationCreated: (conversationId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }

    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val results: List<ProfileDto> = (state as? ChatsViewModel.ChatsUiState.Success)?.searchResults.orEmpty()
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "New conversation",
            leadingIcon = androidx.compose.material.icons.Icons.Default.ArrowBack,
            onLeadingClick = onBack,
            modifier = Modifier
        )

        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    if (it.isNotBlank()) viewModel.searchProfiles(it)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                label = { Text("Search by name or username") },
                singleLine = true,
                leadingIcon = { Icon(imageVector = Icons.Default.PersonSearch, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            )
        }

        when {
            isLoading -> LoadingState(modifier = Modifier.fillMaxSize())
            error != null -> ErrorState(message = error, onRetry = {})
            results.isEmpty() && query.isNotBlank() -> EmptyState(
                title = "No users found",
                description = "Try a different name or username.",
                modifier = Modifier.fillMaxSize()
            )
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items = results, key = { profile -> profile.id }) { profile ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 16.dp)
                                .clickable {
                                    viewModel.createDirectConversation(profile.id) { id ->
                                        if (id != null) onConversationCreated(id)
                                    }
                                }
                            , verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(imageUrl = profile.avatarPath, displayName = profile.displayName, size = 40.dp)
                            androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
                            Column {
                                Text(text = profile.displayName, style = TapChatType.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                profile.username?.let {
                                    Text(text = "@$it", style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
