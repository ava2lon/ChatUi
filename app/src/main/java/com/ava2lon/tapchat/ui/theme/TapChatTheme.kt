package com.ava2lon.tapchat.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.TonalElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * TapChat theme entry point. Wraps MaterialTheme with our fixed brand
 * color schemes and typography, then exposes typed color/shape accessors.
 */
@Composable
fun TapChatTheme(
    darkTheme: Boolean = false,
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

@Composable
fun TapChatThemeDark(content: @Composable () -> Unit) = TapChatTheme(darkTheme = true, content = content)
@Composable
fun TapChatThemeLight(content: @Composable () -> Unit) = TapChatTheme(darkTheme = false, content = content)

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
    containerLowest = Color.White,
    containerLow = TapChatColor.Light.SurfaceVariant,
    containerMedium = TapChatColor.Light.SurfaceDim,
    containerHigh = TapChatColor.Light.SurfaceVariant,
    containerHighest = TapChatColor.Light.SurfaceDim,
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
    containerLowest = TapChatColor.Dark.Surface,
    containerLow = TapChatColor.Dark.SurfaceVariant,
    containerMedium = TapChatColor.Dark.SurfaceDim,
    containerHigh = TapChatColor.Dark.SurfaceVariant,
    containerHighest = TapChatColor.Dark.SurfaceDim,
)

@Stable
object TapChatTypography : androidx.compose.material3.Typography(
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
    labelSmall = TapChatType.labelSmall,
)

@Stable
object TapChatShapes : androidx.compose.material3.Shapes(
    extraSmall = TapChatShape.Small,
    small = TapChatShape.Medium,
    medium = TapChatShape.Message,
    large = TapChatShape.Large,
    extraLarge = TapChatShape.Full
)

/**
 * Typed accessors so UI code never reaches into MaterialTheme directly for
 * brand semantics.
 */
object TapChatPalette {
    val Brand = TapChatColor.Brand
    val BrandContainer = TapChatColor.BrandContainer
    val BrandOnContainer = TapChatColor.BrandOnContainer

    @Composable
    fun Online(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.Online else TapChatColor.Light.Online

    @Composable
    fun Offline(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.Offline else TapChatColor.Light.Offline

    @Composable
    fun Typing(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.Typing else TapChatColor.Light.Typing

    @Composable
    fun OutgoingBubble(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.OutgoingBubble else TapChatColor.Light.OutgoingBubble

    @Composable
    fun IncomingBubble(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.IncomingBubble else TapChatColor.Light.IncomingBubble

    @Composable
    fun IncomingBubbleBorder(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.IncomingBubbleBorder else TapChatColor.Light.IncomingBubbleBorder

    @Composable
    fun TextOnBubble(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) TapChatColor.Dark.TextOnBubble else TapChatColor.Light.TextOnBubble
}
