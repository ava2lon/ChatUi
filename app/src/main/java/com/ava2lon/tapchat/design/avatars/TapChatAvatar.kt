package com.ava2lon.tapchat.design.avatars

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun TapChatAvatar(
    text: String? = null,
    size: Dp = TapChatAvatarSize.Medium,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val initial = text?.take(1)?.uppercase() ?: "?"
    val avatarModifier = modifier
        .size(size)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.secondaryContainer)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Box(modifier = avatarModifier, contentAlignment = Alignment.Center) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

object TapChatAvatarSize {
    val Small = 28.dp
    val Medium = 40.dp
    val Large = 56.dp
    val XLarge = 96.dp
}
