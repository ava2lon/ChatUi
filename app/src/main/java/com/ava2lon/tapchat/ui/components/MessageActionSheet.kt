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
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType

/**
 * WhatsApp-style long-press message action sheet: Reply, Copy, Forward, Edit,
 * Delete, and Select. Caller wires each action to the ViewModel.
 */
@Composable
fun MessageActionSheet(
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MessageActionRow(
            icon = Icons.Default.Reply,
            label = "Reply",
            onClick = onReply
        )
        Spacer(Modifier.height(4.dp))
        MessageActionRow(
            icon = Icons.Default.ContentCopy,
            label = "Copy",
            onClick = onCopy
        )
        Spacer(Modifier.height(4.dp))
        MessageActionRow(
            icon = Icons.Default.Share,
            label = "Forward",
            onClick = onForward
        )
        Spacer(Modifier.height(4.dp))
        MessageActionRow(
            icon = Icons.Default.Edit,
            label = "Edit",
            onClick = onEdit
        )
        Spacer(Modifier.height(4.dp))
        MessageActionRow(
            icon = Icons.Default.Delete,
            label = "Delete",
            destructive = true,
            onClick = onDelete
        )
        Spacer(Modifier.height(4.dp))
        MessageActionRow(
            icon = Icons.Default.CheckBoxOutlineBlank,
            label = "Select",
            onClick = onSelect
        )
    }
}

@Composable
private fun MessageActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = TapChatType.bodyMedium,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
