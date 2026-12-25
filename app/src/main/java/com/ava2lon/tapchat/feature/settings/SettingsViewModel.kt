package com.ava2lon.tapchat.feature.settings

import androidx.hilt.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import com.ava2lon.tapchat.datastore.TapChatDataStore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val dataStore: TapChatDataStore
) : ViewModel() {
    val uiState: StateFlow<SettingsScreenUiState> = dataStore.theme.map { theme ->
        SettingsScreenUiState(theme = theme)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsScreenUiState()
    )
}
