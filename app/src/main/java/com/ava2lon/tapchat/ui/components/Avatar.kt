package com.ava2lon.tapchat.ui.components

import androidx.compose.foundation.Background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.clip
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Painter
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatType
import coil.compose.rememberImagePainter
import coil.request.ImageRequest

/**
 * Circular avatar with an optional online/offline presence badge and a subtle
 * brand ring when selected. Falls back to a color-determined initial badge when
 * no image is provided.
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
    val context = LocalContext.current
    val painter = if (imageUrl.isNullOrBlank()) null else rememberImagePainter(request = ImageRequest.Builder(context).data(imageUrl).build())

    Box(
        modifier = modifier
            .size(size)
            .background(
                brush = if (imageUrl.isNullOrBlank()) avatarBrush(displayName) else Brush.SolidColor(Color.White),
                shape = CircleShape
            )
            .clickable(enabled = onClick != null, onClick = onClick ?: {})
            .border(
                width = if (selected) 2.dp else 0.dp,
                color = if (selected) TapChatPalette.Brand else Color.Transparent,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (painter != null) {
            Image(
                painter = painter,
                contentDescription = null,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(
                text = displayName?.firstOrNull()?.uppercase() ?: "?",
                style = TapChatType.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
        if (online) {
            PresenceBadge(modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun PresenceBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(10.dp)
            .background(TapChatPalette.Online(), CircleShape)
            .border(2.dp, if (MaterialTheme.colorScheme.isDark) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface, CircleShape)
    )
}

private fun avatarBrush(displayName: String?): Brush {
    val hash = (displayName ?: "TapChat").hashCode()
    val colors = listOf(
        Color(0xFF00A884), Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFFEF4444),
        Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF6366F1), Color(0xFFEC4899)
    )
    return Brush.linearGradient(colors = colors.take(6) + colors.takeLast(2))
}
