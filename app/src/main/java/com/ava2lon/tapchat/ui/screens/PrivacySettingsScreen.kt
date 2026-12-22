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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.Divider
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Privacy settings screen. Last seen, read receipts, blocked contacts and
 * profile photo visibility. Toggle state is UI-only until the backend privacy
 * RPCs are wired.
 */
@Composable
fun PrivacySettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var lastSeenContacts by remember { mutableStateOf(true) }      // Everyone
    var readReceipts by remember { mutableStateOf(true) }
    var profilePhotoEveryone by remember { mutableStateOf(true) }
    var groupsEveryone by remember { mutableStateOf(true) }

    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Privacy",
            leadingIcon = Icons.Default.ArrowBack,
            onLeadingClick = onBack,
            modifier = Modifier
        )

        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            item {
                PrivacySection("Last seen & online")
            }
            item {
                PrivacyRow(
                    icon = Icons.Default.AccessTime,
                    title = "Last seen",
                    subtitle = "Who can see your last seen and online status",
                    options = listOf("Everyone", "My contacts", "Nobody"),
                    selected = "Everyone",
                    onSelect = { /* open last seen privacy picker */ }
                )
            }
            item {
                Divider(modifier = Modifier.padding(horizontal = 16.dp))
            }
            item {
                PrivacyToggleRow(
                    icon = Icons.Default.RemoveRedEye,
                    title = "Read receipts",
                    subtitle = "If you turn off read receipts, you won't send or receive read receipts",
                    checked = readReceipts,
                    onCheckedChange = { readReceipts = it }
                )
            }
            item {
                Divider(modifier = Modifier.padding(horizontal = 16.dp))
            }

            item {
                PrivacySection("Profile photo & groups")
            }
            item {
                PrivacyToggleRow(
                    icon = Icons.Default.Person,
                    title = "Profile photo",
                    subtitle = "Everyone",
                    checked = profilePhotoEveryone,
                    onCheckedChange = { profilePhotoEveryone = it }
                )
            }
            item {
                Divider(modifier = Modifier.padding(horizontal = 16.dp))
            }
            item {
                PrivacyToggleRow(
                    icon = Icons.Default.People,
                    title = "Groups",
                    subtitle = "Everyone",
                    checked = groupsEveryone,
                    onCheckedChange = { groupsEveryone = it }
                )
            }
            item {
                Divider(modifier = Modifier.padding(horizontal = 16.dp))
            }

            item {
                PrivacySection("Blocked contacts")
            }
            item {
                BlockedContactsRow(onClick = { /* open blocked contacts list */ })
            }
        }
    }
}

@Composable
private fun PrivacySection(title: String) {
    Text(
        text = title,
        style = TapChatType.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, top = 4.dp)
    )
}

@Composable
private fun PrivacyRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = { onSelect(selected) }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(text = title, style = TapChatType.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = selected,
            style = TapChatType.bodyMedium,
            color = TapChatPalette.Brand
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Default.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun PrivacyToggleRow(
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
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedTrackColor = TapChatPalette.Brand,
                checkedThumbColor = TapChatPalette.Brand
            )
        )
    }
}

@Composable
private fun BlockedContactsRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Block,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(text = "Blocked contacts", style = TapChatType.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text = "View and manage blocked contacts", style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
