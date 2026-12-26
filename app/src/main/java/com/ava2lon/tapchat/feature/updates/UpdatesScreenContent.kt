package com.ava2lon.tapchat.feature.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun UpdatesScreenContent(modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<UpdatesViewModel>()
    val uiState by viewModel.uiState.collectAsState()
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("My Status", style = MaterialTheme.typography.titleLarge)
        Text(
            if (uiState.myStatusAvailable) "Your status is available." else "Status publishing is planned for a future phase.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("Recent updates", style = MaterialTheme.typography.titleMedium)
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) { Text("No recent updates", style = MaterialTheme.typography.bodyLarge) }
    }
}
