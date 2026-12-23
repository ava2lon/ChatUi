package com.ava2lon.tapchat.ui.components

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand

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
        .height(76.dp)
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
                size = 48.dp,
                online = online,
                modifier = Modifier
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
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .width(150.dp)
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
    Icon(
        imageVector = Icons.Default.PushPin,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp)
    )
}

@Composable
private fun MuteChip() {
    Icon(
        imageVector = Icons.Default.VolumeOff,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp)
    )
}

@Composable
fun UnreadBadge(count: Int) {
    Box(
        modifier = Modifier
            .background(Brand, TapChatShape.Full)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = count.coerceAtMost(99).toString(),
            style = TapChatType.labelSmall,
            color = Color.White,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

private val Alignment = androidx.compose.ui.Alignment.Center
