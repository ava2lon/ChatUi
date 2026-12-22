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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.TapChatAppBar
import com.ava2lon.tapchat.ui.theme.TapChatType

@Composable
fun SettingsScreen(
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(title = "Settings")
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(Modifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(displayName = "TapChat", size = 56.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Your account", style = TapChatType.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("Profile details are loaded when profile management is available.", style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                SettingsRow(Icons.Default.Person, "Profile", "Profile editing is not available yet")
                HorizontalDivider()
            }
            item {
                SettingsRow(Icons.Default.Lock, "Privacy", "Privacy controls are not available yet")
                HorizontalDivider()
            }
            item {
                SettingsRow(Icons.Default.Notifications, "Notifications", "Notification preferences are not synced yet")
                HorizontalDivider()
            }
            item {
                SettingsRow(Icons.Default.Help, "Help and support", "Support options are not available yet")
                HorizontalDivider()
            }
            item {
                SettingsRow(
                    icon = Icons.Default.Logout,
                    title = "Sign out",
                    subtitle = "Sign out of this TapChat account",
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
    onClick: (() -> Unit)? = null,
    destructive: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                title,
                style = TapChatType.bodyMedium,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            subtitle?.let { Text(it, style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
