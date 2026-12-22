package com.ava2lon.tapchat.ui.components
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType

/**
 * WhatsApp-style message input: attach, text field, voice recorder and send.
 * The caller supplies the callbacks so the component stays presentational.
 */
@Composable
fun MessageInput(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit,
    onVoicePressed: (Boolean) -> Unit,
    isVoiceRecording: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .background(MaterialTheme.colorScheme.surface, TapChatShape.Large)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionIcon(
                icon = Icons.Default.AttachFile,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { if (enabled) onAttach() },
                enabled = enabled
            )
            Spacer(Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 5,
                    minLines = 1,
                    label = { Text("Message") },
                    colors = TextFieldDefaults.colors(
                        unfocusedContainerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent
                    ),
                    textStyle = TapChatType.bodyMedium,
                    leadingIcon = { if (isVoiceRecording) RecordingDot() }
                )
            }

            Spacer(Modifier.width(8.dp))

            ActionIcon(
                icon = if (isVoiceRecording) Icons.Default.Stop else Icons.Default.Mic,
                tint = if (isVoiceRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { if (enabled) onVoicePressed(!isVoiceRecording) },
                enabled = enabled
            )
            Spacer(Modifier.width(4.dp))

            SendButton(
                onClick = { if (enabled) onSend() },
                enabled = enabled && draft.isNotBlank()
            )
        }
    }
}

@Composable
private fun ActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, TapChatShape.Full)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.align(Alignment.Center).size(20.dp)
        )
    }
}

@Composable
private fun RecordingDot() {
    Box(
        modifier = Modifier
            .size(8.dp)
            .background(MaterialTheme.colorScheme.error, CircleShape)
    )
}

@Composable
private fun SendButton(onClick: () -> Unit, enabled: Boolean) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(if (enabled) TapChatPalette.Brand else MaterialTheme.colorScheme.outlineVariant, TapChatShape.Full)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = Icons.Default.Send,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(20.dp)
        )
    }
}

private val CircleShape = androidx.compose.foundation.shape.CircleShape
