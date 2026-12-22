package com.ava2lon.tapchat.ui.components
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand

/**
 * A single conversation row. Shows avatar, title, preview snippet, timestamp,
 * unread badge and pinned/muted status. Designed for dense list rendering.
 */
@Composable
fun ChatItem(
    title: String,
    preview: String?,
    time: String?,
    avatarUrl: String? = null,
    unreadCount: Int = 0,
    pinned: Boolean = false,
    muted: Boolean = false,
    online: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val itemModifier = Modifier
        .then(modifier)
        .fillMaxWidth()
        .height(72.dp)
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .background(
            color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
            shape = TapChatShape.Medium
        )
        .clickable(onClick = onClick)

    Box(modifier = itemModifier) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(
                imageUrl = avatarUrl,
                displayName = title,
                size = 44.dp,
                online = online,
                selected = selected
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = TapChatType.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .width(160.dp)
                                .wrapContentWidth()
                                .padding(end = 4.dp)
                        )
                        if (pinned) {
                            PinChip()
                        }
                    }
                    Text(
                        text = time ?: "",
                        style = TapChatType.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (unreadCount > 0) {
                        UnreadBadge(count = unreadCount)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = preview.orEmpty(),
                        style = TapChatType.bodyMedium,
                        color = if (unreadCount > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (muted) {
                        MuteChip()
                    }
                }
            }

            Spacer(Modifier.width(12.dp))
        }
    }
}

@Composable
private fun PinChip() {
    Box(
        modifier = Modifier
            .size(16.dp)
            .background(Brand, TapChatShape.Chip)
            .padding(2.dp)
    ) {
        Icon(
            imageVector = Icons.Default.PushPin,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(10.dp)
        )
    }
}

@Composable
private fun MuteChip() {
    Box(
        modifier = Modifier
            .size(16.dp)
            .background(MaterialTheme.colorScheme.outlineVariant, TapChatShape.Chip)
            .padding(2.dp)
    ) {
        Icon(
            imageVector = Icons.Default.NotificationsOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(10.dp)
        )
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    val text = if (count > 99) "99+" else count.toString()
    Box(
        modifier = Modifier
            .size(24.dp)
            .background(Brand, CircleShape)
    ) {
        Text(
            text = text,
            style = TapChatType.labelSmall,
            color = Color.White,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}
