package com.ava2lon.tapchat.ui.components
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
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

import java.text.DateFormat
import java.util.Locale

/**
 * A single message bubble with sender name, body, timestamp, delivery/read
 * status and optional reply context. Outgoing bubbles align right and brand-
 * colored; incoming align left on a surface bubble.
 */
@Composable
fun MessageBubble(
    message: String,
    senderName: String? = null,
    time: String? = null,
    isOutgoing: Boolean = false,
    status: MessageStatus = MessageStatus.Sent,
    repliedTo: String? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bubbleColor = if (isOutgoing) Brand else TapChatPalette.IncomingBubble()
    val textColor = if (isOutgoing) TapChatPalette.TextOnBubble() else MaterialTheme.colorScheme.onSurface
    val border = if (isOutgoing) null else TapChatPalette.IncomingBubbleBorder()

    val contentModifier = Modifier
        .then(modifier)
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 4.dp)
        .padding(
            start = if (isOutgoing) 64.dp else 8.dp,
            end = if (isOutgoing) 8.dp else 64.dp
        )
        .wrapContentWidth()

    Box(modifier = contentModifier) {
        Row(
            modifier = Modifier
                .width(IncomingBubbleMaxWidth)
            ,
            horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start
        ) {
            Column(
                modifier = Modifier
                    .background(bubbleColor)
                    .border(if (border == null) 0.dp else 0.5.dp, border ?: Color.Transparent, TapChatShape.Message)
                    .clip(TapChatShape.Message)
            ) {
                repliedTo?.let {
                    ReplyPreview(text = it)
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = message,
                    style = TapChatType.bodyMedium,
                    color = textColor,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 14.dp)
                        .wrapContentWidth(),
                    maxLines = 7,
                    overflow = TextOverflow.Clip
                )
                if (senderName != null && !isOutgoing) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = senderName,
                        style = TapChatType.labelSmall,
                        color = TapChatPalette.Typing(),
                        modifier = Modifier.padding(bottom = 4.dp, start = 6.dp, end = 6.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp, start = 8.dp, end = 8.dp)
                        .wrapContentWidth()
                ) {
                    if (time != null) {
                        Text(
                            text = time,
                            style = TapChatType.labelSmall,
                            color = if (isOutgoing) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    MessageStatusIcon(status = status, isOutgoing = isOutgoing)
                }
            }
        }
    }
}

private val IncomingBubbleMaxWidth = 260.dp

@Composable
private fun ReplyPreview(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 10.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, TapChatShape.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Reply,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "Replying · $text",
            style = TapChatType.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MessageStatusIcon(status: MessageStatus, isOutgoing: Boolean) {
    if (!isOutgoing) return
    val (icon, tint) = when (status) {
        MessageStatus.Sent -> Pair(Icons.Default.Check, Color.White.copy(alpha = 0.8f))
        MessageStatus.Delivered -> Pair(Icons.Default.Check, Color.White)
        MessageStatus.Read -> Pair(Icons.Default.DoubleCheck, Color.White)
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

private fun formatTime(millis: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(java.util.Date(millis))
}
