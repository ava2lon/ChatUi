package com.ava2lon.tapchat.ui.screens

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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar
import com.ava2lon.tapchat.data.remote.ProfileDto
import androidx.compose.ui.platform.LocalContext

/**
 * New group creation screen. Select participants, enter a group title, and
 * create the group conversation via the existing directory repository.
 */
@Composable
fun NewGroupScreen(
    accountId: String,
    viewModel: com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel,
    onGroupCreated: (groupId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var groupTitle by remember { mutableStateOf("") }
    var participants by remember { mutableStateOf<Set<String>>(emptySet()) }
    var participantsList by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var showContactPicker by remember { mutableStateOf(false) }
    var contactResult by remember { mutableStateOf<Uri?>(null) }

    val context = LocalContext.current
    val pickContactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri: Uri? ->
        contactResult = uri
    }

    // Handle contact picked - resolve to profile and add to participants
    LaunchedEffect(contactResult) {
        contactResult?.let { uri ->
            contactResult = null
            // Look up contact details
            val contentResolver = context.contentResolver
            val contactId = uri.lastPathSegment
            if (contactId != null) {
                val cursor = contentResolver.query(
                    uri,
                    arrayOf(
                        android.provider.ContactsContract.Contacts.DISPLAY_NAME
                    ),
                    null,
                    null,
                    null
                )
                cursor?.use {
                    if (it.moveToFirst()) {
                        val displayName = it.getString(0)
                        // Add as a participant (using contact ID as a placeholder)
                        val newParticipantId = "contact-$contactId"
                        participants = participants + newParticipantId
                        participantsList = participantsList + ProfileDto(
                            id = newParticipantId,
                            displayName = displayName
                        )
                    }
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        com.ava2lon.tapchat.ui.components.animations.ScreenFadeTransition {
            androidx.compose.foundation.layout.Column(modifier = modifier.fillMaxSize()) {
                TapChatAppBar(
                    title = "New group",
                    leadingIcon = Icons.Default.ArrowBack,
                    onLeadingClick = onBack,
                    trailingAction = {
                        IconButton(
                            onClick = {
                                viewModel.createGroupConversation(
                                    title = groupTitle,
                                    participantIds = participants.toList()
                                ) { result ->
                                    if (result != null) onGroupCreated(result)
                                }
                            },
                            enabled = groupTitle.isNotBlank() && participants.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Create group",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    modifier = Modifier
                )

                // Group title
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    OutlinedTextField(
                        value = groupTitle,
                        onValueChange = { groupTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Group name") },
                        placeholder = { Text("Family group") },
                        singleLine = true,
                        leadingIcon = { Icon(imageVector = Icons.Default.People, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                }

                // Participants section
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
                ) {
                    item {
                        Text(
                            text = "Participants (${participants.size})",
                            style = TapChatType.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clickable(onClick = {
                                    pickContactLauncher.launch(
                                        Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI)
                                    )
                                }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = "Add participants",
                                style = TapChatType.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "${participants.size} selected",
                                style = TapChatType.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (participantsList.isNotEmpty()) {
                        item {
                            androidx.compose.foundation.lazy.items(
                                items = participantsList,
                                key = { it.id }
                            ) { profile ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clickable(onClick = { participantsList = participantsList.filter { it.id != profile.id }; participants = participants - profile.id }),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Avatar(
                                        imageUrl = profile.avatarPath,
                                        displayName = profile.displayName,
                                        size = 36.dp,
                                        online = false
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = profile.displayName,
                                        style = TapChatType.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove participant",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            EmptyState(
                                title = "No participants yet",
                                description = "Add at least one participant to create the group.",
                                modifier = Modifier.fillMaxSize().padding(vertical = 24.dp)
                            )
                        }
                    }
                }

                androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.foundation.Modifier.weight(1f))

                Button(
                    onClick = {
                        viewModel.createGroupConversation(
                            title = groupTitle,
                            participantIds = participants.toList()
                        ) { result ->
                            if (result != null) onGroupCreated(result)
                        }
                    },
                    enabled = groupTitle.isNotBlank() && participants.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text("Create group")
                }
            }
        }
    }
}
