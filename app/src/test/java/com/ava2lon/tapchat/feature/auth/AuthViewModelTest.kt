package com.ava2lon.tapchat.feature.auth

import com.ava2lon.tapchat.MainDispatcherRule
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.security.session.SessionSecurityCoordinator
import java.util.UUID
import com.ava2lon.tapchat.calling.notifications.PushTokenRegistrationCoordinator
import org.mockito.kotlin.mock
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class AuthViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun restoresExistingAuthenticatedSession() = runTest {
        val userId = "a8a8eec5-bc45-4a62-8fb4-91d2f5d9e5d1"
        val repository = FakeAuthRepository(MutableStateFlow(AuthSessionState.SignedIn(userId)))
        val viewModel = AuthViewModel(repository, mock<PushTokenRegistrationCoordinator>(), SessionSecurityCoordinator(repository, backgroundScope))

        advanceUntilIdle()

        assertThat(viewModel.uiState.value.session).isEqualTo(AuthSessionState.SignedIn(userId))
    }

    @Test
    fun rejectsInvalidRegistrationBeforeNetworkCall() = runTest {
        val repository = FakeAuthRepository(MutableStateFlow(AuthSessionState.SignedOut))
        val viewModel = AuthViewModel(repository, mock<PushTokenRegistrationCoordinator>(), SessionSecurityCoordinator(repository, backgroundScope))

        viewModel.register("invalid-email","short","")
        advanceUntilIdle()

        assertThat(repository.registerCalls).isEqualTo(0)
        assertThat(viewModel.uiState.value.error).isNotEmpty()
    }

    @Test
    fun signOutLocksSensitiveSessionBeforeSchedulingNetworkCleanup() = runTest {
        val userId = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.SignedIn(userId.toString()))
        val repository = FakeAuthRepository(sessions)
        val gate = SessionSecurityCoordinator(repository, backgroundScope)
        gate.start()
        runCurrent()
        val generation = gate.snapshot.value.generation
        assertThat(gate.unlockAfterIdentityValidation(userId, UUID.randomUUID(), generation)).isTrue()

        val viewModel = AuthViewModel(repository, mock<PushTokenRegistrationCoordinator>(), gate)
        viewModel.signOut()

        assertThat(gate.snapshot.value.locked).isTrue()
        advanceUntilIdle()
        assertThat(sessions.value).isEqualTo(AuthSessionState.SignedOut)
    }

    @Test
    fun successfulLoginUpdatesObservedSession() = runTest {
        val userId = "c7b24d16-4d5f-4b75-bc17-66b09f0ef42c"
        val repository = FakeAuthRepository(MutableStateFlow(AuthSessionState.SignedOut)).apply { loginUserId=userId }
        val viewModel = AuthViewModel(repository, mock<PushTokenRegistrationCoordinator>(), SessionSecurityCoordinator(repository, backgroundScope))

        viewModel.signIn("ava@example.invalid","correct-horse-battery")
        advanceUntilIdle()

        assertThat(repository.lastLoginEmail).isEqualTo("ava@example.invalid")
        assertThat(viewModel.uiState.value.session).isEqualTo(AuthSessionState.SignedIn(userId))
    }

    private class FakeAuthRepository(
        private val session: MutableStateFlow<AuthSessionState>
    ) : AuthRepository {
        var registerCalls=0
        var lastLoginEmail: String?=null
        var loginUserId="c7b24d16-4d5f-4b75-bc17-66b09f0ef42c"
        override fun observeSession() = session
        override suspend fun register(email: String,password: String,displayName: String): Boolean { registerCalls++; return true }
        override suspend fun signIn(email: String,password: String) { lastLoginEmail=email; session.value=AuthSessionState.SignedIn(loginUserId) }
        override suspend fun requestPasswordReset(email: String) = Unit
        override suspend fun updatePassword(newPassword: String) = Unit
        override suspend fun resendSignupConfirmation(email: String) = Unit
        override suspend fun signOut() { session.value=AuthSessionState.SignedOut }
    }
}
