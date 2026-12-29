package com.ava2lon.tapchat.domain.repository

import kotlinx.coroutines.flow.Flow

sealed interface AuthSessionState {
    data object Initializing : AuthSessionState
    data object BackendUnavailable : AuthSessionState
    data object SignedOut : AuthSessionState
    data class SignedIn(val userId: String) : AuthSessionState
    data object RefreshFailed : AuthSessionState
}

interface AuthRepository {
    fun observeSession(): Flow<AuthSessionState>
    suspend fun register(email: String, password: String, displayName: String): Boolean
    suspend fun signIn(email: String, password: String)
    suspend fun requestPasswordReset(email: String)
    suspend fun updatePassword(newPassword: String)
    suspend fun resendSignupConfirmation(email: String)
    suspend fun signOut()
}
