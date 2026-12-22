package com.ava2lon.tapchat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color

@Composable
fun TapChatTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) darkColorScheme(
            primary = TapChatColor.Dark.Primary,
            onPrimary = TapChatColor.Dark.OnPrimary,
            primaryContainer = TapChatColor.Dark.PrimaryContainer,
            onPrimaryContainer = TapChatColor.Dark.OnPrimaryContainer,
            secondary = TapChatColor.Dark.Secondary,
            onSecondary = TapChatColor.Dark.OnSecondary,
            tertiary = TapChatColor.Dark.Tertiary,
            onTertiary = TapChatColor.Dark.OnTertiary,
            background = TapChatColor.Dark.Background,
            onBackground = TapChatColor.Dark.OnBackground,
            surface = TapChatColor.Dark.Surface,
            onSurface = TapChatColor.Dark.OnSurface,
            surfaceVariant = TapChatColor.Dark.SurfaceVariant,
            onSurfaceVariant = TapChatColor.Dark.OnSurfaceVariant,
            error = TapChatColor.Dark.Error,
            onError = TapChatColor.Dark.OnError,
            outline = TapChatColor.Dark.Outline,
            outlineVariant = TapChatColor.Dark.OutlineVariant,
            surfaceDim = TapChatColor.Dark.SurfaceDim
        ) else lightColorScheme(
            primary = TapChatColor.Light.Primary,
            onPrimary = TapChatColor.Light.OnPrimary,
            primaryContainer = TapChatColor.Light.PrimaryContainer,
            onPrimaryContainer = TapChatColor.Light.OnPrimaryContainer,
            secondary = TapChatColor.Light.Secondary,
            onSecondary = TapChatColor.Light.OnSecondary,
            tertiary = TapChatColor.Light.Tertiary,
            onTertiary = TapChatColor.Light.OnTertiary,
            background = TapChatColor.Light.Background,
            onBackground = TapChatColor.Light.OnBackground,
            surface = TapChatColor.Light.Surface,
            onSurface = TapChatColor.Light.OnSurface,
            surfaceVariant = TapChatColor.Light.SurfaceVariant,
            onSurfaceVariant = TapChatColor.Light.OnSurfaceVariant,
            error = TapChatColor.Light.Error,
            onError = TapChatColor.Light.OnError,
            outline = TapChatColor.Light.Outline,
            outlineVariant = TapChatColor.Light.OutlineVariant,
            surfaceDim = TapChatColor.Light.SurfaceDim
        ),
        typography = TapChatTypography,
        shapes = TapChatShapes,
        content = content
    )
}

@Composable fun TapChatThemeDark(content: @Composable () -> Unit) = TapChatTheme(darkTheme = true, content = content)
@Composable fun TapChatThemeLight(content: @Composable () -> Unit) = TapChatTheme(darkTheme = false, content = content)

@Stable
val TapChatTypography = Typography(
    displayLarge = TapChatType.displayLarge,
    displayMedium = TapChatType.headlineLarge,
    displaySmall = TapChatType.displaySmall,
    headlineLarge = TapChatType.headlineLarge,
    headlineMedium = TapChatType.titleLarge,
    headlineSmall = TapChatType.titleMedium,
    titleLarge = TapChatType.titleLarge,
    titleMedium = TapChatType.titleMedium,
    titleSmall = TapChatType.titleSmall,
    bodyLarge = TapChatType.bodyLarge,
    bodyMedium = TapChatType.bodyMedium,
    bodySmall = TapChatType.bodySmall,
    labelLarge = TapChatType.labelLarge,
    labelMedium = TapChatType.labelMedium,
    labelSmall = TapChatType.labelSmall
)

@Stable
val TapChatShapes = Shapes(
    extraSmall = TapChatShape.Small,
    small = TapChatShape.Medium,
    medium = TapChatShape.Message,
    large = TapChatShape.Large,
    extraLarge = TapChatShape.Full
)

object TapChatPalette {
    val Brand = TapChatColor.Brand
    val BrandContainer = TapChatColor.BrandContainer
    val BrandOnContainer = TapChatColor.BrandOnContainer
    @Composable fun Online(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.Online else TapChatColor.Light.Online
    @Composable fun Offline(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.Offline else TapChatColor.Light.Offline
    @Composable fun Typing(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.Typing else TapChatColor.Light.Typing
    @Composable fun OutgoingBubble(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.OutgoingBubble else TapChatColor.Light.OutgoingBubble
    @Composable fun IncomingBubble(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.IncomingBubble else TapChatColor.Light.IncomingBubble
    @Composable fun IncomingBubbleBorder(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.IncomingBubbleBorder else TapChatColor.Light.IncomingBubbleBorder
    @Composable fun TextOnBubble(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.TextOnBubble else TapChatColor.Light.TextOnBubble
}
