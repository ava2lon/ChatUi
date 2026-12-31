package com.ava2lon.tapchat.security.session

import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.AssertTrue
import org.junit.Assert.assertEquals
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
        assertTrue(coordinator.snapshot.value.locked)

        sessions.value = AuthSessionState.SignedIn(account.toString())
        runCurrent()
        val generation = coordinator.snapshot.value.generation
        assertTrue(coordinator.snapshot.value.locked)
        assertFalse(coordinator.isCurrent(account, generation))

        assertTrue(coordinator.unlockAfterIdentityValidation(account, device, generation))
        assertTrue(coordinator.isCurrent(account, generation))

        // Duplicate auth emissions must not invalidate an already validated identity.
        sessions.value = AuthSessionState.SignedIn(account.toString())
        runCurrent()
        assertTrue(coordinator.isCurrent(account, generation))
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

        assertTrue(coordinator.snapshot.value.locked)
        assertFalse(coordinator.unlockAfterIdentityValidation(account, device, staleGeneration))
        val currentGeneration = coordinator.snapshot.value.generation
        assertTrue(coordinator.unlockAfterIdentityValidation(account, device, currentGeneration))
        assertTrue(coordinator.isCurrent(account, currentGeneration))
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
        assertTrue(coordinator.unlockAfterIdentityValidation(accountA, device, generationA))

        sessions.value = AuthSessionState.SignedIn(accountB.toString())
        runCurrent()
        val afterSwitch = coordinator.snapshot.value
        assertTrue(afterSwitch.locked)
        assertEquals(accountB, afterSwitch.accountId)
        assertTrue(afterSwitch.generation > generationA)
        assertFalse(coordinator.isCurrent(accountA, generationA))

        sessions.value = AuthSessionState.RefreshFailed
        runCurrent()
        assertTrue(coordinator.snapshot.value.locked)
        assertEquals(null, coordinator.snapshot.value.accountId)

        sessions.value = AuthSessionState.SignedIn("not-a-uuid")
        runCurrent()
        assertTrue(coordinator.snapshot.value.locked)
        assertEquals(null, coordinator.snapshot.value.accountId)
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
