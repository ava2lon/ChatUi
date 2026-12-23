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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Settings screen. Profile, privacy, blocked contacts, notifications and sign
 * out. Connected to AuthRepository for sign-out. Profile and Privacy open as
 * nested screens within this tab.
 */
@Composable
fun SettingsScreen(
    onSignOut: () -> Unit,
    onSavedMessages: () -> Unit = {},
    onScheduledMessages: () -> Unit = {},
    onStarredMessages: () -> Unit = {},
    onProfile: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onPhone: () -> Unit = {},
    onEmail: () -> Unit = {},
    onChatSettings: () -> Unit = {},
    onStorage: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onLanguage: () -> Unit = {},
    onHelp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var notifications by remember { mutableStateOf(true) }
    var readReceipts by remember { mutableStateOf(true) }
    var mediaAutoDownload by remember { mutableStateOf(true) }

    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Settings",
            modifier = Modifier
        )

        // Profile header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().height(80.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(
                    imageUrl = null,
                    displayName = "You",
                    size = 56.dp,
                    online = true,
                    onClick = onProfile
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text = "TapChat User",
                        style = TapChatType.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "tapchat@example.com",
                        style = TapChatType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            item { SettingsSectionTitle("Account") }
            item {
                SettingsRow(
                    icon = Icons.Default.Person,
                    title = "Profile",
                    subtitle = "Edit your profile and privacy",
                    onClick = onProfile
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Phone,
                    title = "Phone number",
                    subtitle = "Manage your phone number",
                    onClick = onPhone
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Email,
                    title = "Email",
                    subtitle = "Manage your email address",
                    onClick = onEmail
                )
                Divider()
            }

            item { SettingsSectionTitle("Privacy") }
            item {
                SettingsRow(
                    icon = Icons.Default.Lock,
                    title = "Privacy",
                    subtitle = "Blocked contacts, last seen, read receipts",
                    onClick = onPrivacy
                )
                Divider()
            }
            item {
                SettingsToggleRow(
                    icon = Icons.Default.RemoveRedEye,
                    title = "Read receipts",
                    checked = readReceipts,
                    onCheckedChange = { readReceipts = it }
                )
                Divider()
            }

            item { SettingsSectionTitle("Notifications") }
            item {
                SettingsToggleRow(
                    icon = Icons.Default.Notifications,
                    title = "Message notifications",
                    checked = notifications,
                    onCheckedChange = { notifications = it }
                )
                Divider()
            }

            item { SettingsSectionTitle("Chats") }
            item {
                SettingsRow(
                    icon = Icons.Default.Chat,
                    title = "Chats",
                    subtitle = "Theme, wallpapers, chat history",
                    onClick = onChatSettings
                )
                Divider()
            }
            item {
                SettingsToggleRow(
                    icon = Icons.Default.CloudDownload,
                    title = "Media auto-download",
                    subtitle = "Auto-download images, videos and documents",
                    checked = mediaAutoDownload,
                    onCheckedChange = { mediaAutoDownload = it }
                )
                Divider()
            }

            item { SettingsSectionTitle("Storage & Data") }
            item {
                SettingsRow(
                    icon = Icons.Default.Storage,
                    title = "Storage and data usage",
                    subtitle = "Manage storage and network usage",
                    onClick = onStorage
                )
                Divider()
            }

            item { SettingsSectionTitle("App") }
            item {
                SettingsRow(
                    icon = Icons.Default.Palette,
                    title = "Appearance",
                    subtitle = "Theme and wallpaper",
                    onClick = onAppearance
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Language,
                    title = "Language",
                    subtitle = "App language",
                    onClick = onLanguage
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Help,
                    title = "Help center",
                    subtitle = "Support and troubleshooting",
                    onClick = onHelp
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Bookmark,
                    title = "Saved messages",
                    subtitle = "Your personal cloud storage",
                    onClick = onSavedMessages
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Schedule,
                    title = "Scheduled messages",
                    subtitle = "Messages scheduled to send later",
                    onClick = onScheduledMessages
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Star,
                    title = "Starred messages",
                    subtitle = "Bookmarked messages",
                    onClick = onStarredMessages
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Logout,
                    title = "Sign out",
                    subtitle = "Sign out of TapChat",
                    onClick = onSignOut,
                    destructive = true
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = TapChatType.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 4.dp)
    )
}

@Composable
private fun SettingsRow(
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
    }
}

@Composable
private fun SettingsToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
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
                checkedTrackColor = com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand,
                checkedThumbColor = com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
            )
        )
    }
}
