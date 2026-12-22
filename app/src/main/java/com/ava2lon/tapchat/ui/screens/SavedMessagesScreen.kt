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
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Saved Messages screen (Telegram-style). A personal cloud storage for
 * messages, files and notes the user wants to keep. Backed by the
 * "Saved Messages" conversation; UI layer until backend is wired.
 */
@Composable
fun SavedMessagesScreen(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Saved Messages",
            subtitle = "Your personal cloud storage",
            trailingAction = {
                androidx.compose.material3.IconButton(onClick = { /* add saved message */ }) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            modifier = Modifier
        )

        // Quick actions for common saved content
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(
                        imageUrl = null,
                        displayName = "T",
                        size = 40.dp,
                        online = false
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "New note",
                            style = TapChatType.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Save a note, link or file",
                            style = TapChatType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = { /* new note */ }).size(20.dp)
                    )
                }
            }
        }

        EmptyState(
            title = "No saved messages",
            description = "Forward messages here or save links and files to keep them in one place.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
