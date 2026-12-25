package com.ava2lon.tapchat.feature.updates

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class UpdatesScreenUiState(val hasMyStatus: Boolean = false)

@HiltViewModel
class UpdatesViewModel @Inject constructor() : ViewModel() {
    private val mutableUiState = MutableStateFlow(UpdatesScreenUiState())
    val uiState: StateFlow<UpdatesScreenUiState> = mutableUiState
}
