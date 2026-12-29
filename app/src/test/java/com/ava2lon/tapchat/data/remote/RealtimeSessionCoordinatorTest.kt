package com.ava2lon.tapchat.data.remote
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.google.common.truth.Truth.assertThat
import java.util.UUID
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RealtimeSessionCoordinatorTest {
    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun startsForSignedInUserAndStopsWhenSessionEnds() = runTest {
        val userId = UUID.randomUUID()
        val sessions = MutableStateFlow<AuthSessionState>(AuthSessionState.Initializing)
        val manager = FakeRealtimeManager()
        val coordinator = RealtimeSessionCoordinator(FakeAuthRepository(sessions), manager, backgroundScope)
        coordinator.start()
        runCurrent()
        sessions.value = AuthSessionState.SignedIn(userId.toString())
        runCurrent()
        assertThat(manager.startedUsers).containsExactly(userId)
        sessions.value = AuthSessionState.SignedOut
        runCurrent()
        assertThat(manager.stopCalls).isAtLeast(1)
        coordinator.stop()
    }

    private class FakeRealtimeManager : RealtimeSubscriptionManager {
        private val state = MutableStateFlow(RealtimeConnectionState.DISCONNECTED)
        override val connectionState: StateFlow<RealtimeConnectionState> = state
        override val invalidations = MutableSharedFlow<RealtimeInvalidation>().asSharedFlow()
        val startedUsers = mutableListOf<UUID>()
        var stopCalls = 0
        override suspend fun start(userId: UUID) { startedUsers += userId }
        override suspend fun stop() { stopCalls++ }
    }

    private class FakeAuthRepository(private val sessions: MutableStateFlow<AuthSessionState>) : AuthRepository {
        override fun observeSession() = sessions
        override suspend fun register(email: String, password: String, displayName: String) = true
        override suspend fun signIn(email: String, password: String) = Unit
        override suspend fun requestPasswordReset(email: String) = Unit
        override suspend fun updatePassword(newPassword: String) = Unit
        override suspend fun resendSignupConfirmation(email: String) = Unit
        override suspend fun signOut() { sessions.value = AuthSessionState.SignedOut }
    }
}
