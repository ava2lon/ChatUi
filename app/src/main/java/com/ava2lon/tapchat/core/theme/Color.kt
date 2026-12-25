package com.ava2lon.tapchat.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TapChatColors {
    val Brand = Color(0xFF0D6EFD)
    val BrandContainer = Color(0xFFE7F0FF)
    val BrandOn = Color(0xFFFFFFFF)
    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFEF4444)
}

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF0D6EFD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1B3A6B),
    onPrimaryContainer = Color(0xFF0D6EFD),
    secondary = Color(0xFF8A8F98),
    onSecondary = Color(0xFF0A0B0D),
    secondaryContainer = Color(0xFF2A2D32),
    onSecondaryContainer = Color(0xFF8A8F98),
    tertiary = Color(0xFF8A86FF),
    onTertiary = Color(0xFF0A0B0D),
    surface = Color(0xFF0E1013),
    surfaceContainer = Color(0xFF17191D),
    background = Color(0xFF0A0B0D),
    onBackground = Color(0xFFEAEAEA),
    onSurface = Color(0xFFEAEAEA),
    surfaceVariant = Color(0xFF17191D),
    onSurfaceVariant = Color(0xFFA8A8A8),
    outline = Color(0xFF2A2A2A),
    onInverseSurface = Color(0xFF0A0B0D),
    inverseSurface = Color(0xFFEAEAEA),
    inversePrimary = Color(0xFF0D6EFD),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF4A1A1A),
    onErrorContainer = Color(0xFFEF4444)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0D6EFD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE7F0FF),
    onPrimaryContainer = Color(0xFF0D6EFD),
    secondary = Color(0xFF6C757D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF2F3F5),
    onSecondaryContainer = Color(0xFF6C757D),
    tertiary = Color(0xFF6366F1),
    onTertiary = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF7F8FA),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF1A1A1A),
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF2F3F5),
    onSurfaceVariant = Color(0xFF4A4A4A),
    outline = Color(0xFFE0E0E0),
    onInverseSurface = Color(0xFFFFFFFF),
    inverseSurface = Color(0xFF1A1A1A),
    inversePrimary = Color(0xFF0D6EFD),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFFEF4444)
)

@Composable
fun tapChatColorScheme() =
    if (isSystemInDarkTheme()) DarkColorScheme else LightColorScheme
