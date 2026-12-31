package com.ava2lon.tapchat.security.session

import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.google.common.truth.Truth.assertThat
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SessionSecurityCoordinatorTest {
    @Test
    fun startsLockedAndUnlocksOnlyForValidatedCurrentIdentity() = runTest {
        val account = UUID.randomUUID()
        val device = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.Initializing)
        val coordinator = SessionSecurityCoordinator(FakeAuthRepository(sessions), backgroundScope)

        coordinator.start()
        runCurrent()
        assertThat(coordinator.snapshot.value.locked).isTrue()

        sessions.value = AuthSessionState.SignedIn(account.toString())
        runCurrent()
        val generation = coordinator.snapshot.value.generation
        assertThat(coordinator.snapshot.value.locked).isTrue()
        assertThat(coordinator.isCurrent(account, generation)).isFalse()

        assertThat(coordinator.unlockAfterIdentityValidation(account, device, generation)).isTrue()
        assertThat(coordinator.isCurrent(account, generation)).isTrue()

        sessions.value = AuthSessionState.SignedIn(account.toString())
        runCurrent()
        assertThat(coordinator.isCurrent(account, generation)).isTrue()
    }

    @Test
    fun lockInvalidatesStaleBootstrapAndRequiresFreshValidation() = runTest {
        val account = UUID.randomUUID()
        val device = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.SignedIn(account.toString()))
        val coordinator = SessionSecurityCoordinator(FakeAuthRepository(sessions), backgroundScope)

        coordinator.start()
        runCurrent()
        val staleGeneration = coordinator.snapshot.value.generation
        coordinator.lockNow()

        assertThat(coordinator.snapshot.value.locked).isTrue()
        assertThat(coordinator.unlockAfterIdentityValidation(account, device, staleGeneration)).isFalse()
        val currentGeneration = coordinator.snapshot.value.generation
        assertThat(coordinator.unlockAfterIdentityValidation(account, device, currentGeneration)).isTrue()
        assertThat(coordinator.isCurrent(account, currentGeneration)).isTrue()
    }

    @Test
    fun accountSwitchAndUnknownAuthStateFailClosed() = runTest {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val device = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.SignedIn(accountA.toString()))
        val coordinator = SessionSecurityCoordinator(FakeAuthRepository(sessions), backgroundScope)

        coordinator.start()
        runCurrent()
        val generationA = coordinator.snapshot.value.generation
        assertThat(coordinator.unlockAfterIdentityValidation(accountA, device, generationA)).isTrue()

        sessions.value = AuthSessionState.SignedIn(accountB.toString())
        runCurrent()
        val afterSwitch = coordinator.snapshot.value
        assertThat(afterSwitch.locked).isTrue()
        assertThat(afterSwitch.accountId).isEqualTo(accountB)
        assertThat(afterSwitch.generation).isGreaterThan(generationA)
        assertThat(coordinator.isCurrent(accountA, generationA)).isFalse()

        sessions.value = AuthSessionState.RefreshFailed
        runCurrent()
        assertThat(coordinator.snapshot.value.locked).isTrue()
        assertThat(coordinator.snapshot.value.accountId).isNull()

        sessions.value = AuthSessionState.SignedIn("not-a-uuid")
        runCurrent()
        assertThat(coordinator.snapshot.value.locked).isTrue()
        assertThat(coordinator.snapshot.value.accountId).isNull()
    }

    @Test
    fun authenticatedSessionFenceDoesNotUnlockCryptoAndRejectsStaleGeneration() = runTest {
        val account = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.SignedIn(account.toString()))
        val coordinator = SessionSecurityCoordinator(FakeAuthRepository(sessions), backgroundScope)

        coordinator.start()
        runCurrent()
        val generation = coordinator.snapshot.value.generation

        assertThat(coordinator.snapshot.value.locked).isTrue()
        assertThat(coordinator.isAuthenticatedSessionCurrent(account, generation)).isTrue()
        assertThat(coordinator.isCurrent(account, generation)).isFalse()

        coordinator.lockNow()

        assertThat(coordinator.isAuthenticatedSessionCurrent(account, generation)).isFalse()
        assertThat(coordinator.snapshot.value.locked).isTrue()
    }

    @Test
    fun authenticatedSessionFenceRejectsPreviousAccountAfterSwitch() = runTest {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.SignedIn(accountA.toString()))
        val coordinator = SessionSecurityCoordinator(FakeAuthRepository(sessions), backgroundScope)

        coordinator.start()
        runCurrent()
        val generationA = coordinator.snapshot.value.generation
        assertThat(coordinator.isAuthenticatedSessionCurrent(accountA, generationA)).isTrue()

        sessions.value = AuthSessionState.SignedIn(accountB.toString())
        runCurrent()

        assertThat(coordinator.isAuthenticatedSessionCurrent(accountA, generationA)).isFalse()
        assertThat(coordinator.isAuthenticatedSessionCurrent(accountB, coordinator.snapshot.value.generation)).isTrue()
        assertThat(coordinator.snapshot.value.locked).isTrue()
    }

    private class FakeAuthRepository(
        private val sessions: MutableStateFlow<AuthSessionState>
    ) : AuthRepository {
        override fun observeSession() = sessions
        override suspend fun register(email: String, password: String, displayName: String) = true
        override suspend fun signIn(email: String, password: String) = Unit
        override suspend fun requestPasswordReset(email: String) = Unit
        override suspend fun updatePassword(newPassword: String) = Unit
        override suspend fun resendSignupConfirmation(email: String) = Unit
        override suspend fun signOut() { sessions.value = AuthSessionState.SignedOut }
    }
}
