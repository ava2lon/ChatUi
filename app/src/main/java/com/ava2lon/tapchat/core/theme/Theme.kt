package com.ava2lon.tapchat.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object TapChatShapes {
    val ExtraSmall = Shapes(small = dp(4), medium = dp(8), large = dp(12))
    val ExtraLarge = Shapes(small = dp(12), medium = dp(16), large = dp(28))
    val Full = Shapes(small = dp(100), medium = dp(100), large = dp(100))
}

@Composable
fun TapChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = TapChatTypography.composeTypography,
        shapes = Shapes(
            small = dp(8),
            medium = dp(12),
            large = dp(16)
        ),
        content = content
    )
}
