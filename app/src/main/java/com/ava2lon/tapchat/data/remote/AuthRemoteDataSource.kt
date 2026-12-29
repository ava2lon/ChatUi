package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.domain.repository.AuthSessionState
import kotlinx.coroutines.flow.Flow

interface AuthRemoteDataSource {
    fun observeSession(): Flow<AuthSessionState>
    suspend fun register(email: String, password: String, displayName: String): Boolean
    suspend fun signIn(email: String, password: String)
    suspend fun requestPasswordReset(email: String)
    suspend fun updatePassword(newPassword: String)
    suspend fun resendSignupConfirmation(email: String)
    suspend fun signOut()
}
