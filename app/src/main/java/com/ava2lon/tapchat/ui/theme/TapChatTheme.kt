package com.ava2lon.tapchat.ui.theme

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

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun lightColorScheme() = ColorScheme(
    primary = TapChatColor.Light.Primary,
    onPrimary = TapChatColor.Light.OnPrimary,
    primaryContainer = TapChatColor.Light.PrimaryContainer,
    onPrimaryContainer = TapChatColor.Light.OnPrimaryContainer,
    secondary = TapChatColor.Light.Secondary,
    onSecondary = TapChatColor.Light.OnSecondary,
    secondaryContainer = TapChatColor.Light.SecondaryContainer,
    onSecondaryContainer = TapChatColor.Light.OnSecondaryContainer,
    tertiary = TapChatColor.Light.Tertiary,
    onTertiary = TapChatColor.Light.OnTertiary,
    tertiaryContainer = TapChatColor.Light.TertiaryContainer,
    onTertiaryContainer = TapChatColor.Light.OnTertiaryContainer,
    error = TapChatColor.Light.Error,
    onError = TapChatColor.Light.OnError,
    errorContainer = TapChatColor.Light.ErrorContainer,
    onErrorContainer = TapChatColor.Light.OnErrorContainer,
    background = TapChatColor.Light.Background,
    onBackground = TapChatColor.Light.OnBackground,
    surface = TapChatColor.Light.Surface,
    onSurface = TapChatColor.Light.OnSurface,
    surfaceVariant = TapChatColor.Light.SurfaceVariant,
    onSurfaceVariant = TapChatColor.Light.OnSurfaceVariant,
    outline = TapChatColor.Light.Outline,
    outlineVariant = TapChatColor.Light.OutlineVariant,
    inverseSurface = TapChatColor.Light.OnBackground,
    inverseOnSurface = TapChatColor.Light.Background,
    inversePrimary = TapChatColor.Light.Primary,
    surfaceDim = TapChatColor.Light.SurfaceDim,
    surfaceBright = TapChatColor.Light.Surface,
    surfaceTint = TapChatColor.Light.Primary,
    scrim = Color.Black,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = TapChatColor.Light.SurfaceVariant,
    surfaceContainer = TapChatColor.Light.SurfaceDim,
    surfaceContainerHigh = TapChatColor.Light.SurfaceVariant,
    surfaceContainerHighest = TapChatColor.Light.SurfaceDim,
)

private fun darkColorScheme() = ColorScheme(
    primary = TapChatColor.Dark.Primary,
    onPrimary = TapChatColor.Dark.OnPrimary,
    primaryContainer = TapChatColor.Dark.PrimaryContainer,
    onPrimaryContainer = TapChatColor.Dark.OnPrimaryContainer,
    secondary = TapChatColor.Dark.Secondary,
    onSecondary = TapChatColor.Dark.OnSecondary,
    secondaryContainer = TapChatColor.Dark.SecondaryContainer,
    onSecondaryContainer = TapChatColor.Dark.OnSecondaryContainer,
    tertiary = TapChatColor.Dark.Tertiary,
    onTertiary = TapChatColor.Dark.OnTertiary,
    tertiaryContainer = TapChatColor.Dark.TertiaryContainer,
    onTertiaryContainer = TapChatColor.Dark.OnTertiaryContainer,
    error = TapChatColor.Dark.Error,
    onError = TapChatColor.Dark.OnError,
    errorContainer = TapChatColor.Dark.ErrorContainer,
    onErrorContainer = TapChatColor.Dark.OnErrorContainer,
    background = TapChatColor.Dark.Background,
    onBackground = TapChatColor.Dark.OnBackground,
    surface = TapChatColor.Dark.Surface,
    onSurface = TapChatColor.Dark.OnSurface,
    surfaceVariant = TapChatColor.Dark.SurfaceVariant,
    onSurfaceVariant = TapChatColor.Dark.OnSurfaceVariant,
    outline = TapChatColor.Dark.Outline,
    outlineVariant = TapChatColor.Dark.OutlineVariant,
    inverseSurface = TapChatColor.Dark.OnBackground,
    inverseOnSurface = TapChatColor.Dark.Background,
    inversePrimary = TapChatColor.Dark.Primary,
    surfaceDim = TapChatColor.Dark.SurfaceDim,
    surfaceBright = TapChatColor.Dark.Surface,
    surfaceTint = TapChatColor.Dark.Primary,
    scrim = Color.Black,
    surfaceContainerLowest = TapChatColor.Dark.Surface,
    surfaceContainerLow = TapChatColor.Dark.SurfaceVariant,
    surfaceContainer = TapChatColor.Dark.SurfaceDim,
    surfaceContainerHigh = TapChatColor.Dark.SurfaceVariant,
    surfaceContainerHighest = TapChatColor.Dark.SurfaceDim,
)

@Composable
fun TapChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = colorScheme,
        typography = TapChatTypography,
        shapes = TapChatShapes,
        content = content
    )
}

@Stable
val TapChatTypography = Typography(
    displayLarge = TapChatType.displayLarge,
    displayMedium = TapChatType.displayMedium,
    displaySmall = TapChatType.displaySmall,
    headlineLarge = TapChatType.headlineLarge,
    headlineMedium = TapChatType.headlineMedium,
    headlineSmall = TapChatType.headlineSmall,
    titleLarge = TapChatType.titleLarge,
    titleMedium = TapChatType.titleMedium,
    titleSmall = TapChatType.titleSmall,
    bodyLarge = TapChatType.bodyLarge,
    bodyMedium = TapChatType.bodyMedium,
    bodySmall = TapChatType.bodySmall,
    labelLarge = TapChatType.labelLarge,
    labelMedium = TapChatType.labelMedium,
    labelSmall = TapChatType.labelSmall,
)

@Stable
val TapChatShapes = Shapes(
    extraSmall = TapChatShape.Small,
    small = TapChatShape.Medium,
    medium = TapChatShape.Message,
    large = TapChatShape.Large,
    extraLarge = TapChatShape.Full
)

/**
 * Typed accessors for brand semantics.
 */
object TapChatPalette {
    val Brand = TapChatColor.Brand
    val BrandDark = TapChatColor.BrandDark
    val BrandLight = TapChatColor.BrandLight
    val BrandOnContainer = TapChatColor.BrandOnContainer

    @Composable
    fun Online(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.Online else TapChatColor.Light.Online

    @Composable
    fun Offline(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.Offline else TapChatColor.Light.Offline

    @Composable
    fun Typing(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.Typing else TapChatColor.Light.Typing

    @Composable
    fun OutgoingBubble(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.OutgoingBubble else TapChatColor.Light.OutgoingBubble

    @Composable
    fun IncomingBubble(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.IncomingBubble else TapChatColor.Light.IncomingBubble

    @Composable
    fun IncomingBubbleBorder(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.IncomingBubbleBorder else TapChatColor.Light.IncomingBubbleBorder

    @Composable
    fun TextOnBubble(): Color = if (isSystemInDarkTheme()) TapChatColor.Dark.TextOnBubble else TapChatColor.Light.TextOnBubble
}
