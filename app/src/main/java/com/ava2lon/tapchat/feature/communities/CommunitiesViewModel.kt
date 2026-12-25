package com.ava2lon.tapchat.feature.communities

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CommunitiesScreenUiState(val communities: List<String> = emptyList())

@HiltViewModel
class CommunitiesViewModel @Inject constructor() : ViewModel() {
    private val mutableUiState = MutableStateFlow(CommunitiesScreenUiState())
    val uiState: StateFlow<CommunitiesScreenUiState> = mutableUiState
}
