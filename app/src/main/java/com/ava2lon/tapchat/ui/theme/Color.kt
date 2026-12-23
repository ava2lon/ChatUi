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

import androidx.compose.ui.graphics.Color

/**
 * TapChat design system palette.
 * Brand: WhatsApp-inspired teal-green (#075E54).
 * Light and dark themes with fixed brand values for consistent look across devices.
 */
object TapChatColor {
    // Brand. WhatsApp-inspired teal-green.
    val Brand = Color(0xFF075E54)
    val BrandDark = Color(0xFF128C7E)
    val BrandLight = Color(0xFFE7F4F3)
    val BrandOnContainer = Color.White

    // Light theme
    object Light {
        val Background = Color(0xFFF0F2F2)
        val Surface = Color.White
        val SurfaceVariant = Color(0xFFE7EFEC)
        val SurfaceDim = Color(0xFFD7E2DF)

        val OnBackground = Color(0xFF0B1414)
        val OnSurface = Color(0xFF0B1414)
        val OnSurfaceVariant = Color(0xFF4A5A58)

        val Primary = Brand
        val PrimaryContainer = Color(0xFFCCF4F2)
        val OnPrimary = Color.White
        val OnPrimaryContainer = Color(0xFF00332E)

        val Secondary = Color(0xFF3D5A55)
        val SecondaryContainer = Color(0xFFD7E2DF)
        val OnSecondary = Color.White
        val OnSecondaryContainer = Color(0xFF0B1414)

        val Tertiary = Color(0xFF456360)
        val TertiaryContainer = Color(0xFFD7E2DF)
        val OnTertiary = Color.White
        val OnTertiaryContainer = Color(0xFF0B1414)

        val Error = Color(0xFFB3261E)
        val ErrorContainer = Color(0xFFF9DEDA)
        val OnError = Color.White
        val OnErrorContainer = Color(0xFF601410)

        val Outline = Color(0xFF7FA8A2)
        val OutlineVariant = Color(0xFFC9D6D2)

        // Message bubbles
        val OutgoingBubble = Brand
        val IncomingBubble = Color(0xFFFFFFFF)
        val IncomingBubbleBorder = Color(0xFFE7EFEC)

        val TextPrimary = OnSurface
        val TextSecondary = OnSurfaceVariant
        val TextOnBrand = OnPrimary
        val TextOnBubble = Color.White

        val Divider = Color(0xFFE7EFEC)
        val Placeholder = Color(0xFFB7CDCA)

        // Status / presence
        val Online = Color(0xFF22C55E)
        val Offline = Color(0xFF94A3B8)
        val Typing = Secondary

        // Placeholder / skeleton
        val Shimmer = Color(0xFFE2E8E8)
    }

    // Dark theme
    object Dark {
        val Background = Color(0xFF0A1110)
        val Surface = Color(0xFF0F1716)
        val SurfaceVariant = Color(0xFF1C2523)
        val SurfaceDim = Color(0xFF131B1A)

        val OnBackground = Color(0xFFE7EFEC)
        val OnSurface = Color(0xFFE7EFEC)
        val OnSurfaceVariant = Color(0xFF9FB8B2)

        val Primary = Color(0xFF128C7E)
        val PrimaryContainer = Color(0xFF004A37)
        val OnPrimary = Color.Black
        val OnPrimaryContainer = Color(0xFF9FF7E8)

        val Secondary = Color(0xFF8CC7C0)
        val SecondaryContainer = Color(0xFF2C3B38)
        val OnSecondary = Color.Black
        val OnSecondaryContainer = Color(0xFFD1EADD)

        val Tertiary = Color(0xFF8CC7C0)
        val TertiaryContainer = Color(0xFF2C3B38)
        val OnTertiary = Color.Black
        val OnTertiaryContainer = Color(0xFFD1EADD)

        val Error = Color(0xFFF48C84)
        val ErrorContainer = Color(0xFF4A1410)
        val OnError = Color.Black
        val OnErrorContainer = Color(0xFFF9DEDA)

        val Outline = Color(0xFF3E4E4B)
        val OutlineVariant = Color(0xFF23302E)

        val OutgoingBubble = Brand
        val IncomingBubble = Color(0xFF1C2523)
        val IncomingBubbleBorder = Color(0xFF23302E)

        val TextPrimary = OnSurface
        val TextSecondary = OnSurfaceVariant
        val TextOnBrand = Color.Black
        val TextOnBubble = Color.White

        val Divider = Color(0xFF23302E)
        val Placeholder = Color(0xFF5C7A74)

        val Online = Color(0xFF22C55E)
        val Offline = Color(0xFF64748B)
        val Typing = Secondary

        val Shimmer = Color(0xFF2A3E3C)
    }
}
