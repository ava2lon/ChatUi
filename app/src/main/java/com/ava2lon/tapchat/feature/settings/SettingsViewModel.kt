package com.ava2lon.tapchat.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.datastore.TapChatDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class SettingsScreenUiState(val theme: String = "system")

@HiltViewModel
class SettingsViewModel @Inject constructor(
    dataStore: TapChatDataStore
) : ViewModel() {
    val uiState: StateFlow<SettingsScreenUiState> = dataStore.theme.map { theme ->
        SettingsScreenUiState(theme = theme)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsScreenUiState()
    )
}
