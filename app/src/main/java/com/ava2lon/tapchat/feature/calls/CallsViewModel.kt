package com.ava2lon.tapchat.feature.calls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.calling.domain.repository.CallHistoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CallsViewModel @Inject constructor(
    private val historyRepository: CallHistoryRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow(CallsScreenUiState())
    val uiState = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { historyRepository.syncHistory() }
                .onFailure { error -> mutableState.update { it.copy(error = error.message) } }
            historyRepository.observeHistory().collect { calls ->
                mutableState.update { it.copy(calls = calls, isLoading = false) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, error = null) }
            runCatching { historyRepository.syncHistory() }
                .onFailure { error -> mutableState.update { it.copy(error = error.message, isLoading = false) } }
        }
    }
}
