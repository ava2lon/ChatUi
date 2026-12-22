package com.ava2lon.tapchat.ui.components.animations

import androidx.compose.animation.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Animated message appearance with fade + slide up.
 * Used when new messages animate into the conversation list.
 */
@Composable
fun MessageAppearanceAnimation(
    visible: Boolean = true,
    delayMillis: Long = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val fade by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 300,
            delayMillis = delayMillis,
            easing = FastOutSlowInEasing
        )
    )
    val slideY by animateFloatAsState(
        targetValue = if (visible) 0f else 20f,
        animationSpec = tween(
            durationMillis = 300,
            delayMillis = delayMillis,
            easing = FastOutSlowInEasing
        )
    )

    Box(
        modifier = modifier
            .alpha(fade)
            .offset(y = slideY)
    ) {
        content()
    }
}

/**
 * Staggered message list animation - each message appears with increasing delay.
 * Call with index = position in list.
 */
@Composable
fun StaggeredMessageItem(
    index: Int,
    visible: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val delay = (index * 60).coerceAtMost(500)
    MessageAppearanceAnimation(
        visible = visible,
        delayMillis = delay,
        modifier = modifier,
        content = content
    )
}
