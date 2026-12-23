package com.ava2lon.tapchat.ui.components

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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType

@Composable
fun Avatar(
    imageUrl: String? = null,
    displayName: String? = null,
    size: Dp = 40.dp,
    online: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val initial = displayName?.firstOrNull()?.uppercase() ?: "?"
    val bgColor = if (imageUrl.isNullOrBlank()) avatarColor(displayName) else Color.White
    val textColor = if (imageUrl.isNullOrBlank()) Color.White else Color.Black

    Box(
        modifier = modifier
            .size(size)
            .clickable(enabled = onClick != null, onClick = onClick ?: {}),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bgColor,
            shape = TapChatShape.Avatar,
            content = {
                if (imageUrl.isNullOrBlank()) {
                Text(
                    text = initial,
                    style = TapChatType.titleMedium,
                    color = textColor,
                    modifier = Modifier.align(Alignment.Center)
                )
                }
            }
        )
        if (online) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(10.dp),
                    color = TapChatPalette.Online(),
                    shape = TapChatShape.Full,
                    content = {}
                )
            }
        }
    }
}

private fun avatarColor(displayName: String?): Color {
    val hash = (displayName ?: "TapChat").hashCode()
    val colors = listOf(
        Color(0xFF075E54), Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFFEF4444),
        Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF6366F1), Color(0xFFEC4899)
    )
    return colors[Math.abs(hash) % colors.size]
}
