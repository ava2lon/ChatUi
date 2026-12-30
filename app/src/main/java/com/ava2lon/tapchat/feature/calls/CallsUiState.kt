package com.ava2lon.tapchat.feature.calls

import com.ava2lon.tapchat.calling.domain.model.Call

data class CallsScreenUiState(
    val calls: List<Call> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)
