package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.runtime.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Contact picker backed by the Supabase directory search. Used to select
 * contacts for a new direct conversation or to add participants to a group.
 */
@Composable
fun ContactPickerScreen(
    accountId: String,
    viewModel: ChatsViewModel,
    onContactSelected: (profile: ProfileDto) -> Unit,
    onBack: () -> Unit,
    allowMultiple: Boolean = false,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val results = when (state) {
        is ChatsViewModel.ChatsUiState.Success -> state.searchResults
        else -> emptyList()
    }
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = if (allowMultiple) "Select contacts" else "Select contact",
            leadingIcon = Icons.Default.ArrowBack,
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
                title = "No contacts found",
                description = "Try a different name or username.",
                modifier = Modifier.fillMaxSize()
            )
            else -> {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.lazy.PaddingValues(horizontal = 12.dp)
                ) {
                    androidx.compose.foundation.lazy.items(
                        items = results,
                        key = { it.id }
                    ) { profile ->
                        val isSelected = profile.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clickable {
                                    if (allowMultiple) {
                                        selected = if (isSelected) selected - profile.id else selected + profile.id
                                    } else {
                                        onContactSelected(profile)
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(
                                imageUrl = profile.avatarPath,
                                displayName = profile.displayName,
                                size = 40.dp,
                                online = false
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = profile.displayName,
                                    style = TapChatType.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                profile.username?.let {
                                    Text(
                                        text = "@$it",
                                        style = TapChatType.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
