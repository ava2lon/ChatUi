package com.ava2lon.tapchat.feature.updates

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.icons.default.Add
import androidx.compose.material3.icons.default.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ava2lon.tapchat.R

@Composable
fun UpdatesScreenContent(
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp)
) {
    val viewModel = hiltViewModel<UpdatesViewModel>()
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentPadding = contentPadding,
        floatingActionButton = {
            FloatingActionButton(onClick = { /* create status - Phase 2 */ }) {
                Icon(imageVector = Add, contentDescription = "Create status update")
            }
        },
        topBar = {
            TopAppBar(
                title = { Text(text = "Updates") },
                actions = {
                    androidx.compose.material3.IconButton(onClick = {}) {
                        Icon(imageVector = Search, contentDescription = "Search")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Text(text = "My Status", style = MaterialTheme.typography.titleLarge)
            Text(text = uiState.myStatusAvailable.toString(), style = MaterialTheme.typography.bodyMedium)
            Text(text = "Recent updates", style = MaterialTheme.typography.titleMedium)
            Text(text = "No recent updates", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
