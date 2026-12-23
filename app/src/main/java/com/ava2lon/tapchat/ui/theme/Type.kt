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

import androidx.compose.foundation.text.FontFamily
import androidx.compose.ui.text.Font
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em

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

    val displayMedium = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.15.em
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
        fontSize = 32.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.15.em
    )

    val headlineMedium = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.2.em
    )

    val headlineSmall = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        letterSpacing = 0.sp,
        lineHeight = 1.25.em
    )

    val titleLarge = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 1.3.em
    )

    val titleMedium = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 1.3.em
    )

    val titleSmall = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 1.35.em
    )

    val bodyLarge = TextStyle(
        fontFamily = FontFamily(Font(BodyFamily)),
        fontWeight = FontWeight.Regular,
        fontSize = 16.sp,
        letterSpacing = 0.2.sp,
        lineHeight = 1.5.em
    )

    val bodyMedium = TextStyle(
        fontFamily = FontFamily(Font(BodyFamily)),
        fontWeight = FontWeight.Regular,
        fontSize = 14.sp,
        letterSpacing = 0.2.sp,
        lineHeight = 1.5.em
    )

    val bodySmall = TextStyle(
        fontFamily = FontFamily(Font(BodyFamily)),
        fontWeight = FontWeight.Regular,
        fontSize = 12.sp,
        letterSpacing = 0.2.sp,
        lineHeight = 1.4.em
    )

    val labelLarge = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 1.4.em
    )

    val labelMedium = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 1.4.em
    )

    val labelSmall = TextStyle(
        fontFamily = FontFamily(Font(HeadingFamily)),
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 1.3.em
    )
}
