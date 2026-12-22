package com.ava2lon.tapchat.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Premium design-system palette for TapChat.
 *
 * Inspired by WhatsApp's conversational simplicity and Telegram's refined
 * density, expressed through Material 3 dynamic color roles. All colors are
 * fixed brand values so the app looks identical on every device regardless of
 * wallpaper-based dynamic color.
 */
object TapChatColor {
    // Brand. A deep, premium teal-green that signals messaging trust.
    val Brand = Color(0xFF00A884)
    val BrandContainer = Color(0xCC00A884)
    val BrandOnContainer = Color.Black

    // Light theme
    object Light {
        val Background = Color(0xFFF7F9F8)
        val Surface = Color.White
        val SurfaceVariant = Color(0xFFE7EFEC)
        val SurfaceDim = Color(0xFFD7E2DF)

        val OnBackground = Color(0xFF1C2B29)
        val OnSurface = Color(0xFF1C2B29)
        val OnSurfaceVariant = Color(0xFF425854)

        val Primary = Brand
        val PrimaryContainer = Color(0xCCE7F5F0)
        val OnPrimary = Color.White
        val OnPrimaryContainer = Color(0xFF003B2E)

        val Secondary = Color(0xFF3D5A55)
        val SecondaryContainer = Color(0xFFD7E2DF)
        val OnSecondary = Color.White
        val OnSecondaryContainer = Color(0xFF1C2B29)

        val Tertiary = Color(0xFF456360)
        val TertiaryContainer = Color(0xFFD7E2DF)
        val OnTertiary = Color.White
        val OnTertiaryContainer = Color(0xFF1C2B29)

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
    }

    // Dark theme
    object Dark {
        val Background = Color(0xFF0B1110)
        val Surface = Color(0xFF111817)
        val SurfaceVariant = Color(0xFF1C2523)
        val SurfaceDim = Color(0xFF131B1A)

        val OnBackground = Color(0xFFE7EFEC)
        val OnSurface = Color(0xFFE7EFEC)
        val OnSurfaceVariant = Color(0xFF9FB8B2)

        val Primary = Color(0xFF34D399)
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
    }
}
