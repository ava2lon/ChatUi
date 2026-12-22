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
 * Communities screen. Telegram-style community and channel discovery.
 * Backed by the directory/group repositories in the data layer.
 */
@Composable
fun CommunitiesScreen(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Communities",
            subtitle = "Groups and channels",
            trailingAction = {
                androidx.compose.material3.IconButton(onClick = { /* create community */ }) {
                    Icon(imageVector = Icons.Default.AddCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                }
            },
            modifier = Modifier
        )

        EmptyState(
            title = "No communities yet",
            description = "Join or create a community to connect with larger groups.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
