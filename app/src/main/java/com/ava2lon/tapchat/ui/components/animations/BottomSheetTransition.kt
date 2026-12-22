package com.ava2lon.tapchat.ui.components.animations

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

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
                .offset(y = y.dp)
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
