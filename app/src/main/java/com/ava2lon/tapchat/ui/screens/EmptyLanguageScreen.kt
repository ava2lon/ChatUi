package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar

@Composable
fun EmptyLanguageScreen(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TapChatAppBar(
            title = "Language",
            leadingIcon = Icons.Default.ArrowBack,
            onLeadingClick = { /* handled by navigator */ },
            modifier = Modifier
        )
        EmptyState(
            title = "Language",
            description = "Select your app language here.",
            modifier = Modifier.fillMaxSize()
        )
    }
}
