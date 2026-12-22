package com.ava2lon.tapchat.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import com.ava2lon.tapchat.ui.theme.TapChatShape

@Composable
fun ScrollToLatestButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.size(44.dp).clickable(onClick = onClick),
            color = Brand,
            shape = TapChatShape.Full
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Scroll to latest",
                tint = Color.White,
                modifier = Modifier.padding(8.dp).size(28.dp)
            )
        }
    }
}
