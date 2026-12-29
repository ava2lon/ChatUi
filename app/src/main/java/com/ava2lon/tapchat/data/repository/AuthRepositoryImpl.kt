package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.remote.AuthRemoteDataSource
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val remote: AuthRemoteDataSource
) : AuthRepository {
    override fun observeSession(): Flow<AuthSessionState> = remote.observeSession()
    override suspend fun register(email: String, password: String, displayName: String) =
        remote.register(email, password, displayName)
    override suspend fun signIn(email: String, password: String) = remote.signIn(email, password)
    override suspend fun requestPasswordReset(email: String) = remote.requestPasswordReset(email)
    override suspend fun updatePassword(newPassword: String) = remote.updatePassword(newPassword)
    override suspend fun resendSignupConfirmation(email: String) = remote.resendSignupConfirmation(email)
    override suspend fun signOut() = remote.signOut()
}
