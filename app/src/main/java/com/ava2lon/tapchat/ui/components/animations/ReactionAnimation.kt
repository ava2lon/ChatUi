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
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.ava2lon.tapchat.ui.theme.TapChatShape

@Composable
fun ReactionAnimation(
    visible: Boolean = true,
    trigger: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (trigger) 1.2f else 1f,
        animationSpec = spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
        )
    )

    Box(
        modifier = modifier.scale(scale)
    ) {
        content()
    }
}

@Composable
fun ReactionAddedFloat(
    visible: Boolean,
    emoji: String,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val y by animateFloatAsState(
        targetValue = -40f,
        animationSpec = tween(durationMillis = 600, easing = androidx.compose.animation.core.FastOutLinearInEasing)
    )
    val alpha by animateFloatAsState(
        targetValue = 0f,
        animationSpec = tween(durationMillis = 600, easing = androidx.compose.animation.core.FastOutLinearInEasing)
    )

    Box(
        modifier = modifier
            .offset(y = y.dp)
            .alpha(alpha)
    ) {
        androidx.compose.material3.Text(
            text = emoji,
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .background(
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                    shape = TapChatShape.Full
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
