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
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand

/**
 * Attachment preview shown in the composer before sending. Supports image,
 * video, document, audio, location and contact with a remove action.
 */
@Composable
fun AttachmentPreview(
    attachment: AttachmentContent,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, label, subtitle) = when (attachment.type) {
        AttachmentContent.Type.Image -> Triple(Icons.Default.Image, attachment.fileName, "Image")
        AttachmentContent.Type.Video -> Triple(Icons.Default.Videocam, attachment.fileName, "Video")
        AttachmentContent.Type.Audio -> Triple(Icons.Default.Mic, attachment.fileName, "Audio")
        AttachmentContent.Type.Document -> Triple(Icons.Default.Description, attachment.fileName, "Document")
        AttachmentContent.Type.Location -> Triple(Icons.Default.LocationOn, attachment.fileName, "Location")
        AttachmentContent.Type.Contact -> Triple(Icons.Default.Person, attachment.fileName, "Contact")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, TapChatShape.Message),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            color = if (attachment.type == AttachmentContent.Type.Image) Brand else MaterialTheme.colorScheme.surface,
            shape = TapChatShape.Medium
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (attachment.type == AttachmentContent.Type.Image) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.Center).size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = label,
                style = TapChatType.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(200.dp)
            )
            Text(
                text = subtitle,
                style = TapChatType.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Remove attachment",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.clickable(onClick = onRemove).size(20.dp)
        )
    }
}

/**
 * Model describing a staged attachment ready to be sent.
 */
data class AttachmentContent(
    val type: Type,
    val fileName: String,
    val mimeType: String?,
    val sizeBytes: Long? = null,
    val uri: String? = null,
    val caption: String = ""
) {
    enum class Type { Image, Video, Document, Audio, Location, Contact }
}
