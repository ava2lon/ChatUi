package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.TapChatAppBar

@Composable
fun CommunitiesScreen(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(title = "Communities", subtitle = "Groups and channels")
        EmptyState(
            title = "No communities yet",
            description = "Community and channel discovery needs backend support. Existing direct and group conversations remain available from Chats.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
