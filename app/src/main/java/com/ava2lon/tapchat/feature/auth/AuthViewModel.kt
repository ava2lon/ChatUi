package com.ava2lon.tapchat.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.calling.notifications.PushTokenRegistrationCoordinator
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.security.session.SessionSecurityCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthScreenMode {
    LOGIN,
    REGISTER,
    PASSWORD_RESET,
    UPDATE_PASSWORD
}

data class AuthUiState(
    val session: AuthSessionState = AuthSessionState.Initializing,
    val mode: AuthScreenMode = AuthScreenMode.LOGIN,
    val isLoading: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val repository: AuthRepository,
    private val pushTokenRegistrationCoordinator: PushTokenRegistrationCoordinator,
    private val sessionSecurityCoordinator: SessionSecurityCoordinator
) : ViewModel() {

    private val mutableState = MutableStateFlow(AuthUiState())
    val uiState = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeSession().collect { session ->
                mutableState.update { it.copy(session = session) }
                if (session is AuthSessionState.SignedIn) {
                    runCatching { pushTokenRegistrationCoordinator?.refresh() }
                }
            }
        }
    }

    fun show(mode: AuthScreenMode) {
        mutableState.update { it.copy(mode = mode, error = null, message = null) }
    }

    fun clearFeedback() {
        mutableState.update { it.copy(error = null, message = null) }
    }

    fun register(email: String, password: String, displayName: String) = execute {
        require(displayName.isNotBlank()) { "Enter your display name." }
        require(email.isValidEmail()) { "Enter a valid email address." }
        require(password.length >= 8) { "Use a password with at least 8 characters." }
        val confirmationRequired = repository.register(email, password, displayName)
        if (confirmationRequired) {
            mutableState.update {
                it.copy(
                    mode = AuthScreenMode.LOGIN,
                    message = "Account created. Check your email and confirm your address before signing in."
                )
            }
        } else {
            mutableState.update { it.copy(message = "Account created.") }
        }
    }

    fun signIn(email: String, password: String) = execute {
        require(email.isValidEmail()) { "Enter a valid email address." }
        require(password.isNotBlank()) { "Enter your password." }
        repository.signIn(email, password)
        mutableState.update { it.copy(message = "Signed in.") }
    }

    fun requestPasswordReset(email: String) = execute {
        require(email.isValidEmail()) { "Enter a valid email address." }
        repository.requestPasswordReset(email)
        mutableState.update {
            it.copy(
                mode = AuthScreenMode.LOGIN,
                message = "If an account exists for that address, a password reset email has been sent."
            )
        }
    }

    fun updatePassword(password: String, onComplete: () -> Unit) = execute {
        require(password.length >= 8) { "Use a password with at least 8 characters." }
        repository.updatePassword(password)
        mutableState.update { it.copy(message = "Password updated.") }
        onComplete()
    }

    fun resendConfirmation(email: String) = execute {
        require(email.isValidEmail()) { "Enter a valid email address." }
        repository.resendSignupConfirmation(email)
        mutableState.update { it.copy(message = "If confirmation is still pending, a new email has been sent.") }
    }

    fun signOut() {
        // Lock on the caller's thread before scheduling any network-dependent cleanup.
        sessionSecurityCoordinator.lockNow()
        execute {
            runCatching { pushTokenRegistrationCoordinator?.unregisterCurrentDevice() }
            repository.signOut()
            mutableState.update { it.copy(mode = AuthScreenMode.LOGIN, message = null) }
        }
    }

    private fun execute(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, error = null, message = null) }
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(error = error.toUserMessage()) }
            } finally {
                mutableState.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun String.isValidEmail(): Boolean =
        length <= 254 && matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))

    private fun Exception.toUserMessage(): String = when (this) {
        is BackendUnavailableException ->
            "Backend is not configured. Set SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in your local Gradle properties."
        else -> when {
            message?.contains("invalid login credentials", ignoreCase = true) == true ->
                "Email or password is incorrect."
            message?.contains("email not confirmed", ignoreCase = true) == true ->
                "Confirm your email address before signing in."
            message?.contains("already registered", ignoreCase = true) == true ->
                "An account already exists for this email address."
            message?.contains("network", ignoreCase = true) == true ->
                "Network request failed. Check your connection and retry."
            else -> "Authentication request failed. Check your details and try again."
        }
    }
}
