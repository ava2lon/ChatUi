package com.ava2lon.tapchat.feature.communities

import androidx.hilt.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import javax.inject.Inject

@HiltViewModel
class CommunitiesViewModel @Inject constructor() : ViewModel() {
    val uiState: StateFlow<CommunitiesScreenUiState> = stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CommunitiesScreenUiState()
    )
}
