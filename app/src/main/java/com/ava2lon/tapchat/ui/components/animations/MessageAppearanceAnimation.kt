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

@Composable
fun MessageAppearanceAnimation(
    visible: Boolean = true,
    delayMillis: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val fade by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 300,
            delayMillis = delayMillis.toInt(),
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        )
    )
    val slideY by animateFloatAsState(
        targetValue = if (visible) 0f else 20f,
        animationSpec = tween(
            durationMillis = 300,
            delayMillis = delayMillis,
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        )
    )

    Box(
        modifier = modifier
            .alpha(fade)
            .offset(y = slideY.dp)
    ) {
        content()
    }
}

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
