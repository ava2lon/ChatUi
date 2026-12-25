package com.ava2lon.tapchat.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

object TapChatShapes {
    val ExtraSmall = Shapes(small = 4.dp, medium = 8.dp, large = 12.dp)
    val ExtraLarge = Shapes(small = 12.dp, medium = 16.dp, large = 28.dp)
    val Full = Shapes(small = 100.dp, medium = 100.dp, large = 100.dp)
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
            small = 8.dp,
            medium = 12.dp,
            large = 16.dp
        ),
        content = content
    )
}
