package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.TapChatAppBar
import com.ava2lon.tapchat.ui.theme.TapChatType

@Composable
fun UpdatesScreen(accountId: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(title = "Updates", subtitle = "Status updates from your contacts")
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(displayName = "You", size = 52.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("My Status", style = TapChatType.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("Status publishing is not available yet", style = TapChatType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        EmptyState(
            title = "No updates yet",
            description = "Contact status updates will appear here when the status feed is connected.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
