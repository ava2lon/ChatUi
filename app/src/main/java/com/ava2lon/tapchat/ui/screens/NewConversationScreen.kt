package com.ava2lon.tapchat.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.activity.compose.rememberLauncherForActivityResult

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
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
 * Directory search screen used to start a one-to-one conversation. Supports
 * three discovery methods:
 *   - Name search (general)
 *   - Phone number search (WhatsApp-style)
 *   - Username search (Telegram-style)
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
    var searchType by remember { mutableStateOf(DiscoveryType.Name) }
    var showContactConsent by remember { mutableStateOf(false) }
    var contactDiscoveryActive by remember { mutableStateOf(false) }
    var contactMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun discoverContacts() {
        val numbers = readContactPhoneNumbers(context)
        if (numbers.isEmpty()) {
            contactMessage = "No usable phone numbers were found in your contacts."
        } else {
            contactMessage = "Checking ${numbers.size} phone numbers…"
            contactDiscoveryActive = true
            query = ""
            viewModel.findContactsByPhones(numbers)
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) discoverContacts()
        else contactMessage = "Contacts permission was denied. You can still search by name, phone number, or username."
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val results = (state as? ChatsViewModel.ChatsUiState.Success)?.searchResults.orEmpty()
    val isLoading = state is ChatsViewModel.ChatsUiState.Loading ||
        (state as? ChatsViewModel.ChatsUiState.Success)?.isSearching == true
    val error = (state as? ChatsViewModel.ChatsUiState.Error)?.error

    Column(modifier = modifier.fillMaxSize()) {
        if (showContactConsent) {
            AlertDialog(
                onDismissRequest = { showContactConsent = false },
                title = { Text("Find TapChat contacts") },
                text = {
                    Text(
                        "If you continue, TapChat will read up to 500 phone numbers from your address book and send their normalized digits to TapChat to find matching accounts. Contact names and other contact details are not uploaded. This is optional and you can cancel."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showContactConsent = false
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                            discoverContacts()
                        } else {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    }) { Text("Continue") }
                },
                dismissButton = {
                    TextButton(onClick = { showContactConsent = false }) { Text("Cancel") }
                }
            )
        }

        TapChatAppBar(
            title = "New conversation",
            leadingIcon = Icons.Default.ArrowBack,
            onLeadingClick = onBack,
            modifier = Modifier
        )

        fun runSearch(value: String, type: DiscoveryType) {
            when (type) {
                DiscoveryType.Name -> viewModel.searchProfiles(value)
                DiscoveryType.Phone -> viewModel.searchByPhone(value)
                DiscoveryType.Username -> viewModel.searchByUsername(value)
            }
        }

        fun selectSearchType(type: DiscoveryType) {
            if (searchType == type) return
            searchType = type
            contactDiscoveryActive = false
            contactMessage = null
            viewModel.clearDirectorySearch()
            if (query.isNotBlank()) runSearch(query, type)
        }

        Button(
            onClick = {
                contactMessage = null
                showContactConsent = true
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text("Find people in my contacts")
        }
        contactMessage?.let { message ->
            Text(
                text = message,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                style = TapChatType.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Discovery type tabs
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DiscoveryChip("Name", DiscoveryType.Name, searchType, ::selectSearchType)
            Spacer(Modifier.width(8.dp))
            DiscoveryChip("Phone", DiscoveryType.Phone, searchType, ::selectSearchType)
            Spacer(Modifier.width(8.dp))
            DiscoveryChip("Username", DiscoveryType.Username, searchType, ::selectSearchType)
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
                onValueChange = { value ->
                    query = value
                    contactDiscoveryActive = false
                    contactMessage = null
                    if (value.isBlank()) {
                        viewModel.clearDirectorySearch()
                    } else {
                        runSearch(value, searchType)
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
            error != null -> ErrorState(
                message = error,
                onRetry = { if (query.isNotBlank()) runSearch(query, searchType) }
            )
            results.isEmpty() && (query.isNotBlank() || contactDiscoveryActive) && !isLoading -> EmptyState(
                title = if (contactDiscoveryActive) "No TapChat contacts found" else "No users found",
                description = if (contactDiscoveryActive) "None of the matched phone numbers belong to a TapChat account." else "Try a different ${searchType.label.lowercase()}.",
                modifier = Modifier.fillMaxSize()
            )
            else -> {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items = results, key = { it.id }) { profile ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 16.dp)
                                .clickable {
                                    viewModel.createDirectConversation(profile.id) { id -> id?.let(onConversationCreated) }
                                }
                            , verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(imageUrl = profile.avatarPath, displayName = profile.displayName, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(text = profile.displayName, style = TapChatType.titleMedium, color = MaterialTheme.colorScheme.onSurface)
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
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryChip(
    label: String,
    value: DiscoveryType,
    current: DiscoveryType,
    onClick: (DiscoveryType) -> Unit
) {
    val selected = current == value
    FilterChip(
        selected = selected,
        onClick = { onClick(value) },
        label = { Text(text = label, color = if (selected) Brand else MaterialTheme.colorScheme.onSurfaceVariant) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (selected) Brand.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
            selectedContainerColor = Brand.copy(alpha = 0.15f)
        )
    )
}

enum class DiscoveryType {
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


/**
 * Read only phone-number values after the user has consented and Android has
 * granted READ_CONTACTS. Names and other contact fields are never queried.
 */
private fun readContactPhoneNumbers(context: Context): List<String> {
    val numbers = linkedSetOf<String>()
    val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
    context.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        projection,
        null,
        null,
        null
    )?.use { cursor ->
        val numberColumn = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
        if (numberColumn >= 0) {
            while (cursor.moveToNext() && numbers.size < 500) {
                val digits = cursor.getString(numberColumn).orEmpty().filter(Char::isDigit)
                if (digits.length in 7..15) numbers.add(digits)
            }
        }
    }
    return numbers.toList()
}
