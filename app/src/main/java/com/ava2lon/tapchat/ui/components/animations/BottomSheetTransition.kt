package com.ava2lon.tapchat.ui.components.animations

import androidx.compose.animation.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.ava2lon.tapchat.ui.theme.TapChatShape

/**
 * Bottom sheet slide-up transition. Content slides up from the bottom edge
 * with a slight scale and fade (Telegram/WhatsApp style).
 */
@Composable
fun BottomSheetTransition(
    visible: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val y by animateFloatAsState(
        targetValue = if (visible) 0f else 60f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioHighBouncy,
            stiffness = Spring.StiffnessMedium
        )
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 250)
    )
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.95f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioHighBouncy,
            stiffness = Spring.StiffnessMedium
        )
    )

    if (visible) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .offset(y = y)
                .alpha(alpha)
                .scale(scale)
        ) {
            content()
        }
    }
}

/**
 * Dismissible overlay dim that fades in/out behind bottom sheets and dialogs.
 */
@Composable
fun SheetOverlayDim(
    visible: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 0.32f else 0f,
        animationSpec = tween(durationMillis = 250)
    )

    if (visible) {
        androidx.compose.foundation.layout.Box(
            modifier = modifier
                .fillMaxSize()
                .alpha(alpha)
                .background(androidx.compose.material3.MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                .clickable(onClick = onClick)
        )
    }
}
