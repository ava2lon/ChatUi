package com.ava2lon.tapchat.security.session

import com.ava2lon.tapchat.di.ApplicationScope
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Process-local fail-closed gate for future E2EE operations.
 *
 * Authentication alone never unlocks this gate. A crypto identity bootstrapper must
 * validate the active account/device identity and call unlockAfterIdentityValidation.
 */
data class SessionSecuritySnapshot(
    val generation: Long = 0,
    val accountId: UUID? = null,
    val deviceId: UUID? = null,
    val locked: Boolean = true
)

@Singleton
class SessionSecurityCoordinator @Inject constructor(
    private val authRepository: AuthRepository,
    @ApplicationScope private val scope: CoroutineScope
) {
    private val monitor = Any()
    private val mutableSnapshot = MutableStateFlow(SessionSecuritySnapshot())
    val snapshot: StateFlow<SessionSecuritySnapshot> = mutableSnapshot.asStateFlow()
    private var observedAccountId: UUID? = null
    private var started = false
    private var observer: Job? = null

    fun start() {
        synchronized(monitor) {
            if (started) return
            started = true
            observer = scope.launch {
                authRepository.observeSession().collect(::onAuthSession)
            }
        }
    }

    /** Close access synchronously before sign-out or any account-switch side effect. */
    fun lockNow() {
        synchronized(monitor) {
            val current = mutableSnapshot.value
            mutableSnapshot.value = current.copy(
                generation = current.generation + 1,
                deviceId = null,
                locked = true
            )
        }
    }

    /**
     * Unlock only after a future crypto bootstrapper has authenticated the local device
     * identity against the active account. Stale asynchronous bootstrap results are rejected.
     */
    fun unlockAfterIdentityValidation(
        accountId: UUID,
        deviceId: UUID,
        expectedGeneration: Long
    ): Boolean = synchronized(monitor) {
        val current = mutableSnapshot.value
        if (current.generation != expectedGeneration ||
            current.accountId != accountId ||
            observedAccountId != accountId ||
            current.locked.not()
        ) {
            // The current snapshot is locked by default; successful validation is the
            // only transition allowed to change it to unlocked.
            if (current.generation != expectedGeneration ||
                current.accountId != accountId ||
                observedAccountId != accountId
            ) return@synchronized false
        }
        mutableSnapshot.value = current.copy(deviceId = deviceId, locked = false)
        true
    }

    fun isCurrent(accountId: UUID, generation: Long): Boolean {
        val current = mutableSnapshot.value
        return !current.locked &&
            current.accountId == accountId &&
            current.generation == generation
    }

    private fun onAuthSession(session: AuthSessionState) {
        synchronized(monitor) {
            val nextAccount = (session as? AuthSessionState.SignedIn)
                ?.userId
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            val current = mutableSnapshot.value
            if (nextAccount == null) {
                if (observedAccountId != null || current.accountId != null) {
                    mutableSnapshot.value = SessionSecuritySnapshot(
                        generation = current.generation + 1
                    )
                } else if (!current.locked || current.deviceId != null) {
                    mutableSnapshot.value = current.copy(
                        generation = current.generation + 1,
                        accountId = null,
                        deviceId = null,
                        locked = true
                    )
                }
                observedAccountId = null
                return
            }

            if (observedAccountId != nextAccount) {
                mutableSnapshot.value = SessionSecuritySnapshot(
                    generation = current.generation + 1,
                    accountId = nextAccount,
                    locked = true
                )
                observedAccountId = nextAccount
            } else if (current.accountId != nextAccount || !current.locked) {
                // A repeated authenticated status must not silently unlock or reset state.
                mutableSnapshot.value = current.copy(
                    accountId = nextAccount,
                    deviceId = null,
                    locked = true
                )
            }
        }
    }
}
