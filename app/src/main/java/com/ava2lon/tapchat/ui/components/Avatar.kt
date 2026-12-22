package com.ava2lon.tapchat.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.align
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatType

/**
 * Circular avatar with an optional online/offline presence badge. Falls back
 * to a color-determined initial badge when no image is provided.
 */
@Composable
fun Avatar(
    imageUrl: String? = null,
    displayName: String? = null,
    size: Dp = 40.dp,
    online: Boolean = false,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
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
            color = bgColor,
            shape = CircleShape,
            modifier = Modifier.fillMaxSize()
        ) {
            if (imageUrl.isNullOrBlank()) {
                Text(
                    text = initial,
                    style = TapChatType.titleMedium,
                    color = textColor
                )
            }
        }
        if (online) {
            PresenceBadge()
        }
    }
}

@Composable
private fun PresenceBadge() {
    Box(
        modifier = Modifier
            .size(10.dp)
            .align(Alignment.BottomEnd),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = TapChatPalette.Online(),
            shape = CircleShape,
            modifier = Modifier.size(8.dp)
        )
    }
}

private fun avatarColor(displayName: String?): Color {
    val hash = (displayName ?: "TapChat").hashCode()
    val colors = listOf(
        Color(0xFF00A884), Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFFEF4444),
        Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF6366F1), Color(0xFFEC4899)
    )
    return colors[Math.abs(hash) % colors.size]
}
