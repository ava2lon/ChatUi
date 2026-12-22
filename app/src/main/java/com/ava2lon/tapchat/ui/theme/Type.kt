package com.ava2lon.tapchat.ui.theme

import androidx.compose.foundation.text.FontFamily
import androidx.compose.ui.text.Font
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em

/**
 * Premium typography scale. Headings use a tight, refined tracking while body
 * text is sized for comfortable, dense conversation reading.
 */
object TapChatType {
    private const val HeadingFamily = "sans-serif-medium"
    private const val BodyFamily = "sans-serif"

    val displayLarge = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = (-0.25).sp,
        lineHeight = 1.1.em
    )

    val displaySmall = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.25).sp,
        lineHeight = 1.2.em
    )

    val headlineLarge = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = (-0.25).sp,
        lineHeight = 1.2.em
    )

    val titleLarge = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.2.em
    )

    val titleMedium = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.3.em
    )

    val titleSmall = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.3.em
    )

    val bodyLarge = TextStyle(
        fontFamily = FontFamily(Font(BodyFamily)),
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.5.em
    )

    val bodyMedium = TextStyle(
        fontFamily = FontFamily(Font(BodyFamily)),
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.5.em
    )

    val bodySmall = TextStyle(
        fontFamily = FontFamily(Font(BodyFamily)),
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.4.em
    )

    val labelLarge = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.4.em
    )

    val labelMedium = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 0.05.em,
        lineHeight = 1.4.em
    )

    val labelSmall = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 0.08.em,
        lineHeight = 1.3.em
    )
}
