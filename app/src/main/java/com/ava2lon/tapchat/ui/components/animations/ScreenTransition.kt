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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Screen-level fade transition. Use when navigating between screens
 * to avoid abrupt appearance changes.
 */
@Composable
fun ScreenFadeTransition(
    content: @Composable () -> Unit,
    animationSpec: AnimationSpec<Float> = tween(
        durationMillis = 250,
        easing = FastOutSlowInEasing
    ),
    modifier: Modifier = Modifier
) {
    val alpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = animationSpec
    )

    Box(
        modifier = modifier.alpha(alpha)
    ) {
        content()
    }
}

/**
 * Screen-level slide transition. Content slides up from the bottom.
 * Used for bottom-sheet style screens and modal overlays.
 */
@Composable
fun ScreenSlideTransition(
    visible: Boolean = true,
    content: @Composable () -> Unit,
    animationSpec: AnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioHighBouncy,
        stiffness = Spring.StiffnessMedium
    ),
    modifier: Modifier = Modifier
) {
    val y by animateFloatAsState(
        targetValue = if (visible) 0f else 30f,
        animationSpec = animationSpec
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 200)
    )

    if (visible) {
        Box(
            modifier = modifier
                .offset(y = y)
                .alpha(alpha)
        ) {
            content()
        }
    }
}

/**
 * FAB scale interaction - scales down on press, springs back on release.
 */
@Composable
fun FabInteraction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    PressFeedback(
        onClick = onClick,
        enabled = enabled,
        scalePressed = 0.88f,
        modifier = modifier,
        content = content
    )
}
