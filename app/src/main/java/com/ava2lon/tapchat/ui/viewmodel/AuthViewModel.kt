package com.ava2lon.tapchat.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.remote.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runCatching

/**
 * Authentication state and operations. Credentials live only in Supabase Auth
 * and the secure session cache; nothing is written to Room or preferences.
 */
class AuthViewModel(private val authRepository: AuthRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState.Loading)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val session = runCatching { authRepository.currentSessionId() }
                .getOrNull()
            _uiState.value = if (session != null) AuthUiState.SignedIn(session) else AuthUiState.SignedOut
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            val result = runCatching {
                authRepository.signIn(email, password)
                authRepository.currentSessionId()
            }
            _uiState.value = when {
                result.isFailure -> AuthUiState.Error(result.exceptionOrNull()?.message ?: "Sign in failed")
                else -> AuthUiState.SignedIn(result.getOrThrow())
            }
        }
    }

    fun signUp(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            val result = runCatching {
                authRepository.signUp(email, password)
                authRepository.currentSessionId()
            }
            _uiState.value = when {
                result.isFailure -> AuthUiState.Error(result.exceptionOrNull()?.message ?: "Sign up failed")
                else -> AuthUiState.SignedIn(result.getOrThrow())
            }
        }
    }

    fun sendPasswordReset(email: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            val result = runCatching { authRepository.sendPasswordReset(email) }
            _uiState.value = when {
                result.isFailure -> AuthUiState.Error(result.exceptionOrNull()?.message ?: "Reset failed")
                else -> AuthUiState.Message("Password reset email sent.")
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            val result = runCatching { authRepository.signOut() }
            _uiState.value = when {
                result.isFailure -> AuthUiState.Error(result.exceptionOrNull()?.message ?: "Sign out failed")
                else -> AuthUiState.SignedOut
            }
        }
    }

    sealed class AuthUiState {
        object Loading : AuthUiState()
        object SignedOut : AuthUiState()
        data class SignedIn(val accountId: String) : AuthUiState()
        data class Error(val message: String) : AuthUiState()
        data class Message(val message: String) : AuthUiState()
    }
}
