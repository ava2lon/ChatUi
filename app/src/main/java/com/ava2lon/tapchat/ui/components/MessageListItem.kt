package com.ava2lon.tapchat.ui.components

import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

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
import androidx.compose.ui.unit.sp
import com.ava2lon.tapchat.data.local.MessageEntity
import com.ava2lon.tapchat.ui.components.animations.PressFeedback
import com.ava2lon.tapchat.ui.components.animations.ReactionAnimation
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * A single conversation message row with full WhatsApp/Telegram-style states:
 * delivery/read indicators, edited and deleted markers, reply previews,
 * forwarded indicators, reaction chips and long-press action surface.
 *
 * Animations:
 *   - Press feedback (scale down on tap)
 *   - Reaction chips with scale-pop animation
 */
@Composable
fun MessageListItem(
    message: MessageEntity,
    accountId: String,
    isGroup: Boolean = false,
    showSenderName: Boolean = false,
    status: MessageStatus = MessageStatus.Sent,
    repliedTo: String? = null,
    reactions: List<MessageReaction> = emptyList(),
    onLongClick: (() -> Unit)? = null,
    onReply: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isOutgoing = message.senderId == accountId
    val isDeleted = message.deletedAt != null
    val isEdited = message.editedAt != null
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
            if (showSenderName && !isOutgoing && isGroup) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, bottom = 2.dp)) {
                    Text(
                        text = message.senderId.take(2).uppercase(),
                        style = TapChatType.labelSmall,
                        color = TapChatPalette.Typing(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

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
                    // Press feedback on the whole message
                    PressFeedback(
                        onClick = { /* tap to select / reply */ },
                        modifier = Modifier.fillMaxWidth().clip(TapChatShape.Message)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Reply preview
                            if (repliedTo.isNotBlank()) {
                                ReplyPreview(text = repliedTo)
                                Spacer(Modifier.height(4.dp))
                            }

                            // Deleted message
                            if (isDeleted) {
                                DeletedMessageIndicator()
                            } else {
                                Text(
                                    text = message.body,
                                    style = TapChatType.bodyMedium,
                                    color = textColor,
                                    modifier = Modifier
                                        .padding(vertical = 10.dp, horizontal = 14.dp)
                                        .wrapContentWidth(),
                                    maxLines = 7,
                                    overflow = TextOverflow.Clip
                                )
                            }

                            // Edited indicator
                            if (isEdited) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "edited",
                                    style = TapChatType.labelSmall.copy(fontSize = 10.sp),
                                    color = if (isOutgoing) Color.White.copy(alpha = 0.7f) else TapChatPalette.Typing(),
                                    modifier = Modifier.padding(bottom = 4.dp, start = 6.dp, end = 6.dp)
                                )
                            }

                            // Forwarded indicator
                            if (message.metadataJson.contains("forwarded", ignoreCase = true)) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Forwarded",
                                    style = TapChatType.labelSmall.copy(fontSize = 10.sp),
                                    color = if (isOutgoing) Color.White.copy(alpha = 0.7f) else TapChatPalette.Typing(),
                                    modifier = Modifier.padding(bottom = 4.dp, start = 6.dp, end = 6.dp)
                                )
                            }

                            // Time + status row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp, start = 8.dp, end = 8.dp)
                                    .wrapContentWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Text(
                                    text = formatTime(message.createdAt),
                                    style = TapChatType.labelSmall,
                                    color = statusColor,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                                MessageStatusIcon(status = status, isOutgoing = isOutgoing)
                            }
                        }
                    }

                    // Reactions chip row with pop animation
                    if (reactions.isNotEmpty()) {
                        ReactionsChipRow(reactions = reactions)
                    }
                }
            }
        }
    }
}

/**
 * Compact inline reply preview shown above a replied-to message bubble.
 */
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

/**
 * Centered indicator shown when a message has been deleted.
 */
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

/**
 * Reaction pill row rendered beneath a message bubble with pop animation.
 */
@Composable
private fun ReactionsChipRow(reactions: List<MessageReaction>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, top = 2.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.Start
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

/**
 * Single reaction chip with count and "me" highlight.
 */
@Composable
private fun ReactionChip(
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

/**
 * Model describing a single reaction on a message.
 */
private data class MessageReaction(
    val emoji: String,
    val count: Int,
    val me: Boolean = false
)

private fun formatTime(millis: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
}
