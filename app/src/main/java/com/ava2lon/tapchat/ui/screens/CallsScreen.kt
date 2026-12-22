package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar

/**
 * Calls screen. Call history and quick voice/video call actions.
 */
@Composable
fun CallsScreen(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Calls",
            trailingAction = {
                androidx.compose.material3.IconButton(onClick = { /* new call */ }) {
                    Icon(imageVector = Icons.Default.AddCall, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                }
            },
            modifier = Modifier
        )

        EmptyState(
            title = "No call history",
            description = "Your voice and video calls will appear here.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
