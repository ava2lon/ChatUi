package com.ava2lon.tapchat.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun SettingsScreenContent(
    onProfileClick: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = hiltViewModel<SettingsViewModel>()
    val uiState by viewModel.uiState.collectAsState()
    Column(modifier = modifier.fillMaxSize()) {
        ListItem(
            headlineContent = { Text("Profile") },
            supportingContent = { Text("Edit your name, username, photo and discovery preferences") },
            modifier = Modifier.clickable(onClick = onProfileClick)
        )
        ListItem(headlineContent = { Text("Account") }, supportingContent = { Text("Supabase Auth account") })
        ListItem(headlineContent = { Text("Privacy") }, supportingContent = { Text("Read receipts and profile visibility") })
        ListItem(headlineContent = { Text("Notifications") })
        ListItem(headlineContent = { Text("Storage and data") })
        ListItem(headlineContent = { Text("Help") })
        ListItem(headlineContent = { Text("Appearance") }, supportingContent = { Text("Current theme: ${uiState.theme}") })
        Button(onClick = onSignOut) { Text("Sign out") }
    }
}
