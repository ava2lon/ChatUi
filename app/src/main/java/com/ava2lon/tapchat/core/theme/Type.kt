package com.ava2lon.tapchat.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object TapChatTypography {
    val DisplayLarge = TextStyle(
        fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp
    )
    val DisplayMedium = TextStyle(
        fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp
    )
    val HeadlineLarge = TextStyle(
        fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp
    )
    val HeadlineMedium = TextStyle(
        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp
    )
    val TitleLarge = TextStyle(
        fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp
    )
    val TitleMedium = TextStyle(
        fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp
    )
    val BodyLarge = TextStyle(
        fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp
    )
    val BodyMedium = TextStyle(
        fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp
    )
    val BodySmall = TextStyle(
        fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp
    )
    val LabelLarge = TextStyle(
        fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp
    )
    val LabelMedium = TextStyle(
        fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp
    )
    val LabelSmall = TextStyle(
        fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp
    )

    val composeTypography = Typography(
        displayLarge = DisplayLarge,
        displayMedium = DisplayMedium,
        headlineLarge = HeadlineLarge,
        headlineMedium = HeadlineMedium,
        titleLarge = TitleLarge,
        titleMedium = TitleMedium,
        bodyLarge = BodyLarge,
        bodyMedium = BodyMedium,
        bodySmall = BodySmall,
        labelLarge = LabelLarge,
        labelMedium = LabelMedium,
        labelSmall = LabelSmall
    )
}
