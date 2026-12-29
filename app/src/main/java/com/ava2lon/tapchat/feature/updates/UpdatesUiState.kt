package com.ava2lon.tapchat.feature.updates

data class UpdatesScreenUiState(
    val myStatusAvailable: Boolean = false,
    val recentUpdates: List<String> = emptyList(),
    val viewedUpdates: List<String> = emptyList()
)
