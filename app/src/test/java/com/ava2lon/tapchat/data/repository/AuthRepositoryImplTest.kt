package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.remote.AuthRemoteDataSource
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AuthRepositoryImplTest {
    @Test
    fun observesRestoredSessionAndDelegatesAuthOperations() = runTest {
        val userId = "a8a8eec5-bc45-4a62-8fb4-91d2f5d9e5d1"
        val remote = FakeAuthRemoteDataSource(MutableStateFlow(AuthSessionState.SignedIn(userId)))
        val repository = AuthRepositoryImpl(remote)

        assertThat(repository.observeSession().first()).isEqualTo(AuthSessionState.SignedIn(userId))
        assertThat(repository.register("ava@example.invalid","a-strong-test-password","Ava")).isTrue()
        repository.signIn("ava@example.invalid","a-strong-test-password")
        repository.requestPasswordReset("ava@example.invalid")
        repository.updatePassword("another-strong-test-password")
        repository.resendSignupConfirmation("ava@example.invalid")
        repository.signOut()

        assertThat(remote.lastRegisteredEmail).isEqualTo("ava@example.invalid")
        assertThat(remote.lastResetEmail).isEqualTo("ava@example.invalid")
        assertThat(remote.lastUpdatedPassword).isEqualTo("another-strong-test-password")
        assertThat(remote.lastResentEmail).isEqualTo("ava@example.invalid")
        assertThat(repository.observeSession().first()).isEqualTo(AuthSessionState.SignedOut)
    }

    private class FakeAuthRemoteDataSource(
        private val state: MutableStateFlow<AuthSessionState>
    ) : AuthRemoteDataSource {
        var lastRegisteredEmail: String? = null
        var lastResetEmail: String? = null
        var lastUpdatedPassword: String? = null
        var lastResentEmail: String? = null
        override fun observeSession() = state
        override suspend fun register(email: String,password: String,displayName: String): Boolean {
            lastRegisteredEmail=email
            return true
        }
        override suspend fun signIn(email: String,password: String) {
            state.value=AuthSessionState.SignedIn("c7b24d16-4d5f-4b75-bc17-66b09f0ef42c")
        }
        override suspend fun requestPasswordReset(email: String) { lastResetEmail=email }
        override suspend fun updatePassword(newPassword: String) { lastUpdatedPassword=newPassword }
        override suspend fun resendSignupConfirmation(email: String) { lastResentEmail=email }
        override suspend fun signOut() { state.value=AuthSessionState.SignedOut }
    }
}
