package com.ava2lon.tapchat.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun SettingsScreenContent(
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp)
) {
    val viewModel = hiltViewModel<SettingsViewModel>()
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentPadding = contentPadding,
        topBar = { TopAppBar(title = { Text(text = "Settings") }) }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            ListItem(
                text = { Text(text = "Profile") },
                leadingIcon = { androidx.compose.material3.Icon(
                    imageVector = androidx.compose.material3.icons.filled.Person,
                    contentDescription = "Profile") }
            )
            ListItem(text = { Text(text = "Account") })
            ListItem(text = { Text(text = "Privacy") })
            ListItem(text = { Text(text = "Notifications") })
            ListItem(text = { Text(text = "Storage and data") })
            ListItem(text = { Text(text = "Help") })
            androidx.compose.material3.Divider()
            Text(text = "Theme: ${uiState.theme}", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
