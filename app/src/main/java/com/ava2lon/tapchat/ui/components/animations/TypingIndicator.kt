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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand

/**
 * Animated typing indicator with three bouncing dots (WhatsApp/Telegram style).
 * Shows when a contact is typing.
 */
@Composable
fun TypingIndicator(
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    var dot1 by remember { mutableStateOf(0f) }
    var dot2 by remember { mutableStateOf(0f) }
    var dot3 by remember { mutableStateOf(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { frameTimeNanos ->
                val phase = (frameTimeNanos / 1_000_000_000.0).toFloat() % 1.4f
                dot1 = animateBounce(phase)
                dot2 = animateBounce(phase - 0.45f)
                dot3 = animateBounce(phase - 0.9f)
            }
        }
    }

    Row(
        modifier = modifier
            .height(20.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
    ) {
        TypingDot(scale = dot1, color = Brand)
        TypingDot(scale = dot2, color = Brand)
        TypingDot(scale = dot3, color = Brand)
    }
}

private fun animateBounce(phase: Float): Float {
    val cycle = (phase % 1.4f + 1.4f) % 1.4f
    return when {
        cycle < 0.7f -> cycle / 0.7f
        else -> (1.4f - cycle) / 0.7f
    }
}

@Composable
private fun TypingDot(scale: Float, color: Color) {
    val animatedScale = animateFloatAsState(
        targetValue = scale,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
    )
    Surface(
        modifier = Modifier.size(8.dp),
        color = color,
        shape = androidx.compose.foundation.shape.CircleShape
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(animatedScale.value)
        )
    }
}
