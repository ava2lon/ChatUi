package com.ava2lon.tapchat.ui.components.animations

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import kotlin.math.sin

@Composable
fun WaveformAnimation(
    visible: Boolean = true,
    barCount: Int = 5,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val levels = remember(barCount) { List(barCount.coerceAtLeast(1)) { mutableFloatStateOf(0.3f) } }
    LaunchedEffect(barCount, visible) {
        while (true) {
            withFrameNanos { frameTimeNanos ->
                val seconds = frameTimeNanos / 1_000_000_000.0
                levels.forEachIndexed { index, state ->
                    val phase = seconds * 3.0 + index * 0.3
                    state.floatValue = (0.25 + 0.35 * sin(phase)).toFloat().coerceIn(0.08f, 1f)
                }
            }
        }
    }
    Row(
        modifier = modifier.height(32.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        levels.forEach { level ->
            val height by animateDpAsState(
                targetValue = (level.floatValue * 24f).dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium),
                label = "waveformBarHeight"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(height)
                    .background(Brand, CircleShape)
            )
        }
    }
}
