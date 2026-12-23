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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Chip
import androidx.compose.material3.ChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import com.ava2lon.tapchat.ui.theme.TapChatType

/**
 * Discovery method for finding users: by name, phone number (WhatsApp-style),
 * or username (Telegram-style).
 */
enum class DiscoveryType { Name, Phone, Username }

/**
 * Chip for selecting the discovery type in contact picker screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryChip(
    label: String,
    value: DiscoveryType,
    current: DiscoveryType,
    onClick: (DiscoveryType) -> Unit
) {
    val selected = current == value
    Chip(
        onClick = { onClick(value) },
        selected = selected,
        modifier = Modifier,
        colors = ChipDefaults.colors(
            containerColor = if (selected) Brand.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
            selectedContainerColor = Brand.copy(alpha = 0.15f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            val icon = when (value) {
                DiscoveryType.Name -> Icons.Default.Person
                DiscoveryType.Phone -> Icons.Default.Phone
                DiscoveryType.Username -> Icons.Default.AccountCircle
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Brand else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = TapChatType.labelMedium,
                color = if (selected) Brand else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
