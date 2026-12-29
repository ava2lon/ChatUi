package com.ava2lon.tapchat.feature.communities

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class CommunitiesViewModel @Inject constructor() : ViewModel() {
    val uiState: StateFlow<CommunitiesScreenUiState> =
        MutableStateFlow(CommunitiesScreenUiState())
}
