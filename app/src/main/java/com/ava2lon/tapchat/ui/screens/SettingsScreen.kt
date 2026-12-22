package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Settings screen. Profile, privacy, blocked contacts, notifications and sign
 * out. Connected to AuthRepository for sign-out.
 */
@Composable
fun SettingsScreen(
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Settings",
            modifier = Modifier
        )

        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().height(80.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(displayName = "You", size = 56.dp, online = true)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(text = "TapChat User", style = TapChatType.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(text = "tapchat@example.com", style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            item {
                SettingsRow(
                    icon = Icons.Default.Person,
                    title = "Profile",
                    subtitle = "Edit your profile and privacy",
                    onClick = { /* profile */ }
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Lock,
                    title = "Privacy",
                    subtitle = "Blocked contacts, last seen, read receipts",
                    onClick = { /* privacy */ }
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Notifications,
                    title = "Notifications",
                    subtitle = "Message and status notifications",
                    onClick = { /* notifications */ }
                )
                Divider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Help,
                    title = "Help center",
                    subtitle = "Support and troubleshooting",
                    onClick = { /* help */ }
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
private fun Divider() {
    androidx.compose.material3.Divider(Modifier.fillMaxWidth())
}
