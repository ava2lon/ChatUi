package com.ava2lon.tapchat.ui.components.animations

import androidx.compose.animation.core.*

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

import androidx.compose.animation.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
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

@Composable
fun WaveformAnimation(
    visible: Boolean = true,
    barCount: Int = 5,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val states = (0 until barCount).map { index ->
        var level by remember { mutableStateOf(0.3f) }
        level
    }

    LaunchedEffect(Unit) {
        withFrameNanos { frameTimeMillis ->
            val time = frameTimeMillis / 1_000_000_000.0
            states.forEachIndexed { index, state ->
                val offset = index * 0.3
                val level = (0.25 + 0.35 * Math.sin(time * 3.0 + offset).toFloat()).coerceIn(0f, 1f)
                state.value = level
            }
        }
    }

    Row(
        modifier = modifier.height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
    ) {
        states.forEachIndexed { index, level ->
            val animatedHeight = animateFloatAsState(
                targetValue = level.value * 24.dp,
                animationSpec = spring(dampingRatio = androidx.compose.animation.Spring.DampingRatioHighBouncy, stiffness = androidx.compose.animation.Spring.StiffnessMedium)
            )
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(4.dp)
                    .background(Brand)
                    .align(Alignment.Bottom)
                    .height(animatedHeight.value)
            )
        }
    }
}
