package com.ava2lon.tapchat.feature.communities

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

@Composable
fun CommunitiesScreenContent(
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp)
) {
    val viewModel = hiltViewModel<CommunitiesViewModel>()
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentPadding = contentPadding,
        floatingActionButton = {
            FloatingActionButton(onClick = { /* create community - Phase 2 */ }) {
                Icon(imageVector = Add, contentDescription = "New community")
            }
        },
        topBar = {
            TopAppBar(title = { Text(text = "Communities") },
                actions = { androidx.compose.material3.IconButton(onClick = {}) { Icon(imageVector = Search, contentDescription = "Search") } })
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (uiState.communities.isEmpty()) {
                Text(text = "No communities yet", style = MaterialTheme.typography.titleLarge)
                Text(text = "Create or join a community", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
