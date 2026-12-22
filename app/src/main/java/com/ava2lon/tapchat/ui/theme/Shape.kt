package com.ava2lon.tapchat.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Consistent, premium rounding across cards, bubbles, dialogs and inputs.
 * Larger containers use a softer radius; small interactive elements stay crisp.
 */
object TapChatShape {
    val Full = RoundedCornerShape(28.dp)
    val Large = RoundedCornerShape(20.dp)
    val Medium = RoundedCornerShape(14.dp)
    val Small = RoundedCornerShape(8.dp)
    val Message = RoundedCornerShape(16.dp)
    val Chip = RoundedCornerShape(10.dp)
    val Pill = RoundedCornerShape(20.dp)
    val BottomSheet = RoundedCornerShape(24.dp)
}
