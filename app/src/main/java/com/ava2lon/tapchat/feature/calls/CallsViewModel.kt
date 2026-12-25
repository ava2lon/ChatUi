package com.ava2lon.tapchat.feature.calls

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CallsScreenUiState(val callHistory: List<String> = emptyList())

@HiltViewModel
class CallsViewModel @Inject constructor() : ViewModel() {
    private val mutableUiState = MutableStateFlow(CallsScreenUiState())
    val uiState: StateFlow<CallsScreenUiState> = mutableUiState
}
