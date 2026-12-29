package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.data.remote.SupabaseConfig
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

class BackendUnavailableException : IllegalStateException("Supabase is not configured for this build.")

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val clientProvider: SupabaseClientProvider
) : AuthRepository {

    override fun observeSession(): Flow<AuthSessionState> {
        val client = clientProvider.client ?: return flowOf(AuthSessionState.BackendUnavailable)
        return client.auth.sessionStatus.map { status ->
            when (status) {
                SessionStatus.Initializing -> AuthSessionState.Initializing
                is SessionStatus.Authenticated -> AuthSessionState.SignedIn(status.session.user?.id.orEmpty())
                is SessionStatus.NotAuthenticated -> AuthSessionState.SignedOut
                is SessionStatus.RefreshFailure -> AuthSessionState.RefreshFailed
            }
        }
    }

    override suspend fun register(email: String, password: String, displayName: String): Boolean {
        val client = requireClient()
        client.auth.signUpWith(Email, redirectUrl = SupabaseConfig.AUTH_REDIRECT_URL) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject {
                put("display_name", displayName.trim())
            }
        }
        // A null sign-up result/session is expected when email confirmation is enabled.
        return client.auth.currentSessionOrNull() == null
    }

    override suspend fun signIn(email: String, password: String) {
        requireClient().auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    }

    override suspend fun requestPasswordReset(email: String) {
        requireClient().auth.resetPasswordForEmail(
            email = email.trim(),
            redirectUrl = SupabaseConfig.AUTH_REDIRECT_URL
        )
    }

    override suspend fun updatePassword(newPassword: String) {
        requireClient().auth.updateUser {
            password = newPassword
        }
    }

    override suspend fun resendSignupConfirmation(email: String) {
        requireClient().auth.resendEmail(
            type = OtpType.Email.SIGNUP,
            email = email.trim(),
            redirectUrl = SupabaseConfig.AUTH_REDIRECT_URL
        )
    }

    override suspend fun signOut() {
        requireClient().auth.signOut()
    }

    private fun requireClient() =
        clientProvider.client ?: throw BackendUnavailableException()
}
