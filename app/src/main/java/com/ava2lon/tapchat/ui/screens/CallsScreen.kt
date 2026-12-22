package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.TapChatAppBar

@Composable
fun CallsScreen(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(title = "Calls")
        EmptyState(
            title = "No call history",
            description = "Voice and video calling is not connected yet. Call history will appear here when calling is implemented.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
