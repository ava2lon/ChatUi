package com.ava2lon.tapchat.design.listitems

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.design.avatars.TapChatAvatar
import com.ava2lon.tapchat.design.badges.UnreadBadge
import com.ava2lon.tapchat.domain.model.ConversationSummary

@Composable
fun ChatListItem(
    conversation: ConversationSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(56.dp)
            .clickable(onClick = onClick),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        TapChatAvatar(text = conversation.title, size = com.ava2lon.tapchat.design.avatars.TapChatAvatarSize.Medium)
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = conversation.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = conversation.lastMessagePreview ?: "No messages yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        androidx.compose.foundation.layout.Column {
            Text(
                text = conversation.lastMessageAt.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            UnreadBadge(
                count = conversation.unreadCount,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd)
            )
        }
    }
}
