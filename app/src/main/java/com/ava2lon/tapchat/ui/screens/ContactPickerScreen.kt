package com.ava2lon.tapchat.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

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
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand

/**
 * Contact picker backed by the Supabase directory search. Supports three
 * discovery methods matching WhatsApp and Telegram:
 *   - Name search (general)
 *   - Phone number search (WhatsApp-style)
 *   - Username search (Telegram-style)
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
    val searchType by remember { mutableStateOf<DiscoveryType>(DiscoveryType.Name) }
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

        // Discovery type tabs
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DiscoveryChip("Name", DiscoveryType.Name, searchType) { searchType = it }
            Spacer(Modifier.width(8.dp))
            DiscoveryChip("Phone", DiscoveryType.Phone, searchType) { searchType = it }
            Spacer(Modifier.width(8.dp))
            DiscoveryChip("Username", DiscoveryType.Username, searchType) { searchType = it }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) {
            val label = when (searchType) {
                DiscoveryType.Name -> "Search by name"
                DiscoveryType.Phone -> "Search by phone number"
                DiscoveryType.Username -> "Search by username"
            }
            val hint = when (searchType) {
                DiscoveryType.Name -> "John Doe"
                DiscoveryType.Phone -> "+1 234 567 8900"
                DiscoveryType.Username -> "@johndoe"
            }
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    when (searchType) {
                        DiscoveryType.Name -> {
                            if (it.isNotBlank()) viewModel.searchProfiles(it)
                        }
                        DiscoveryType.Phone -> {
                            if (it.isNotBlank()) viewModel.searchByPhone(it)
                        }
                        DiscoveryType.Username -> {
                            if (it.isNotBlank()) viewModel.searchByUsername(it)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                label = { Text(label) },
                placeholder = { Text(hint) },
                singleLine = true,
                leadingIcon = { Icon(imageVector = Icons.Default.PersonSearch, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            )
        }

        when {
            isLoading -> LoadingState(modifier = Modifier.fillMaxSize())
            error != null -> ErrorState(message = error, onRetry = {})
            results.isEmpty() && query.isNotBlank() -> EmptyState(
                title = "No contacts found",
                description = "Try a different ${searchType.label.toLowerCase()}.",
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    profile.username?.let {
                                        Text(
                                            text = "@$it",
                                            style = TapChatType.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(end = 8.dp)
                                        )
                                    }
                                    profile.phoneNumber?.let {
                                        Text(
                                            text = it,
                                            style = TapChatType.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Brand,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoveryChip(
    label: String,
    value: DiscoveryType,
    current: DiscoveryType,
    onClick: (DiscoveryType) -> Unit
) {
    val selected = current == value
    Chip(
        onClick = { onClick(value) },
        selected = selected,
        modifier = Modifier,
        colors = ChipDefaults.colors(
            containerColor = if (selected) Brand.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
            selectedContainerColor = Brand.copy(alpha = 0.15f)
        )
    ) {
        Text(text = label, color = if (selected) Brand else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class DiscoveryType {
    Name,
    Phone,
    Username;

    val label: String
        get() = when (this) {
            Name -> "Name"
            Phone -> "Phone"
            Username -> "Username"
        }
}
