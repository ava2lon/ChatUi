package com.ava2lon.tapchat.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.launch

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.components.TapChatAppBar
import com.ava2lon.tapchat.data.remote.ProfileDto

/**
 * Group info screen (Telegram/WhatsApp-style). Group settings, administrators,
 * members list, media, links and documents. UI layer until backend group
 * management RPCs are wired.
 */
@Composable
fun GroupInfoScreen(
    groupName: String,
    memberCount: Int,
    onBack: () -> Unit,
    onEditGroup: () -> Unit = {},
    onAddMembers: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pickContactLauncher = remember {
        context.registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
            if (uri != null) {
                // Contact picked - in a full implementation this would add the contact to the group
            }
        }
    }

    var groupTitle by remember { mutableStateOf(groupName) }
    var disappearingMessages by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Group info",
            leadingIcon = Icons.Default.ArrowBack,
            onLeadingClick = onBack,
            trailingAction = {
                IconButton(onClick = onEditGroup) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit group",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            modifier = Modifier
        )

        // Group header: photo, name, edit
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(
                    imageUrl = null,
                    displayName = groupTitle,
                    size = 80.dp,
                    online = false,
                    onClick = { /* change group photo */ }
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = groupTitle,
                    onValueChange = { groupTitle = it },
                    modifier = Modifier.fillMaxWidth().width(300.dp),
                    label = { Text("Group name") },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "$memberCount members",
                    style = TapChatType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            item {
                GroupSettingsRow(
                    icon = Icons.Default.People,
                    title = "Members",
                    subtitle = "$memberCount participants",
                    onClick = { /* open members list */ }
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.AddCircleOutline,
                    title = "Add members",
                    subtitle = "Invite more people to the group",
                    onClick = {
                        onAddMembers?.invoke()
                        pickContactLauncher.launch(
                            Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI)
                        )
                    }
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.Security,
                    title = "Group administrators",
                    subtitle = "Manage admins and permissions",
                    onClick = { /* open admins */ }
                )
                Divider()
            }
            item {
                GroupToggleRow(
                    icon = Icons.Default.AccessTime,
                    title = "Disappearing messages",
                    subtitle = "New messages disappear after a set time",
                    checked = disappearingMessages,
                    onCheckedChange = { disappearingMessages = it }
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.Chat,
                    title = "Chat settings",
                    subtitle = "Wallpaper, notifications, chat theme",
                    onClick = { /* chat settings */ }
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.MediaLibrary,
                    title = "Media, links and docs",
                    subtitle = "Shared media, links and documents",
                    onClick = { /* media */ }
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.Search,
                    title = "Search",
                    subtitle = "Search in this conversation",
                    onClick = { /* search conversation */ }
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.Clear,
                    title = "Clear chat",
                    subtitle = "Delete all messages",
                    onClick = { /* clear */ },
                    destructive = true
                )
                Divider()
            }
            item {
                GroupSettingsRow(
                    icon = Icons.Default.ExitToApp,
                    title = "Exit group",
                    subtitle = "Leave this group",
                    onClick = { /* exit group - would show confirmation dialog */ },
                    destructive = true
                )
            }
        }
    }
}

@Composable
private fun Divider(modifier: Modifier = Modifier) {
    androidx.compose.material3.Divider(modifier = modifier)
}

@Composable
private fun GroupSettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(text = title, style = TapChatType.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            subtitle?.let {
                Text(text = it, style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = Icons.Default.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun GroupToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(vertical = 4.dp)
            .clickable(onClick = { onCheckedChange(!checked) }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(text = title, style = TapChatType.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                subtitle?.let {
                    Text(text = it, style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedTrackColor = TapChatPalette.Brand,
                checkedThumbColor = TapChatPalette.Brand
            )
        )
    }
}
