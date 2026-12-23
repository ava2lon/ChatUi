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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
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
import com.ava2lon.tapchat.ui.components.animations.PressFeedback
import com.ava2lon.tapchat.ui.components.animations.ReactionAnimation
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessageBubble(
    message: String,
    accountId: String,
    senderId: String,
    time: String? = null,
    status: MessageStatus = MessageStatus.Sent,
    isEdited: Boolean = false,
    isDeleted: Boolean = false,
    repliedTo: String? = null,
    reactions: List<MessageReaction> = emptyList(),
    onLongClick: (() -> Unit)? = null,
    onReply: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isOutgoing = senderId == accountId
    val bubbleColor = if (isOutgoing) Brand else TapChatPalette.IncomingBubble()
    val textColor = if (isOutgoing) TapChatPalette.TextOnBubble() else MaterialTheme.colorScheme.onSurface
    val statusColor = if (isOutgoing) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .then(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(bubbleColor)
                        .clip(TapChatShape.Message)
                ) {
                    PressFeedback(
                        onClick = { /* tap to select */ },
                        modifier = Modifier.fillMaxWidth().clip(TapChatShape.Message)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Reply preview
                            if (!repliedTo.isNullOrBlank()) {
                                ReplyPreview(text = repliedTo)
                                Spacer(Modifier.height(4.dp))
                            }

                            if (isDeleted) {
                                DeletedMessageIndicator()
                            } else {
                                Text(
                                    text = message,
                                    style = TapChatType.bodyMedium,
                                    color = textColor,
                                    modifier = Modifier
                                        .padding(vertical = 10.dp, horizontal = 14.dp)
                                        .wrapContentWidth(),
                                    maxLines = 7,
                                    overflow = TextOverflow.Clip
                                )
                            }

                            if (isEdited) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "edited",
                                    style = TapChatType.labelSmall.copy(fontSize = 10.sp),
                                    color = if (isOutgoing) Color.White.copy(alpha = 0.7f) else TapChatPalette.Typing(),
                                    modifier = Modifier.padding(bottom = 4.dp, start = 6.dp, end = 6.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp, start = 8.dp, end = 8.dp)
                                    .wrapContentWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (time != null) {
                                    Text(
                                        text = time,
                                        style = TapChatType.labelSmall,
                                        color = statusColor,
                                        modifier = Modifier.padding(end = 4.dp)
                                    )
                                }
                                if (isOutgoing) {
                                    MessageStatusIcon(status = status)
                                }
                            }
                        }
                    }
                }

                if (reactions.isNotEmpty()) {
                    ReactionsChipRow(reactions = reactions)
                }
            }
        }
    }
}

@Composable
private fun ReplyPreview(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, TapChatShape.Small)
    ) {
        Icon(
            imageVector = Icons.Default.Reply,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text.take(60),
            style = TapChatType.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DeletedMessageIndicator() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp, horizontal = 14.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, TapChatShape.Message)
    ) {
        Text(
            text = "This message was deleted",
            style = TapChatType.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
fun MessageStatusIcon(status: MessageStatus) {
    val (icon, tint) = when (status) {
        MessageStatus.Sent -> Pair(Icons.Default.Check, Color.White.copy(alpha = 0.8f))
        MessageStatus.Delivered -> Pair(Icons.Default.Check, Color.White)
        MessageStatus.Read -> Pair(Icons.Default.DoneAll, Color.White)
        MessageStatus.Sending -> Pair(Icons.Default.HourglassEmpty, Color.White.copy(alpha = 0.6f))
        MessageStatus.Failed -> Pair(Icons.Default.ErrorOutline, Color(0xFFF48C84))
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(14.dp)
    )
}

enum class MessageStatus {
    Sending, Sent, Delivered, Read, Failed
}

@Composable
fun ReactionsChipRow(reactions: List<MessageReaction>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, top = 2.dp, bottom = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Start
    ) {
        reactions.forEachIndexed { index, reaction ->
            ReactionAnimation(
                visible = true,
                modifier = Modifier
            ) {
                ReactionChip(
                    emoji = reaction.emoji,
                    count = reaction.count,
                    me = reaction.me
                )
            }
            Spacer(Modifier.width(6.dp))
        }
    }
}

@Composable
fun ReactionChip(
    emoji: String,
    count: Int,
    me: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val bg = if (me) Brand.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = Modifier
            .background(bg, TapChatShape.Full)
            .clickable(enabled = onClick != null, onClick = onClick ?: {}),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = emoji, style = TapChatType.bodyMedium, modifier = Modifier.padding(end = 4.dp))
            Text(
                text = count.toString(),
                style = TapChatType.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

data class MessageReaction(
    val emoji: String,
    val count: Int,
    val me: Boolean = false
)

private fun formatTime(millis: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
}
