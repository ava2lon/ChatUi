package com.ava2lon.tapchat.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.navigation.TapChatNavGraph

@Composable
fun TapChatRoot(
    passwordRecoveryPending: Boolean,
    onPasswordRecoveryComplete: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    if (state.session is AuthSessionState.SignedIn && !passwordRecoveryPending) {
        TapChatNavGraph()
    } else {
        AuthFlowScreen(
            state = state,
            passwordRecoveryPending = passwordRecoveryPending,
            onLogin = viewModel::signIn,
            onRegister = viewModel::register,
            onPasswordReset = viewModel::requestPasswordReset,
            onUpdatePassword = { password -> viewModel.updatePassword(password, onPasswordRecoveryComplete) },
            onResendConfirmation = viewModel::resendConfirmation,
            onModeChange = viewModel::show
        )
    }
}

@Composable
private fun AuthFlowScreen(
    state: AuthUiState,
    passwordRecoveryPending: Boolean,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onPasswordReset: (String) -> Unit,
    onUpdatePassword: (String) -> Unit,
    onResendConfirmation: (String) -> Unit,
    onModeChange: (AuthScreenMode) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }

    val mode = if (passwordRecoveryPending) AuthScreenMode.UPDATE_PASSWORD else state.mode

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("TapChat", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(
                when (mode) {
                    AuthScreenMode.LOGIN -> "Sign in to continue"
                    AuthScreenMode.REGISTER -> "Create your TapChat account"
                    AuthScreenMode.PASSWORD_RESET -> "Reset your password"
                    AuthScreenMode.UPDATE_PASSWORD -> "Choose a new password"
                },
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(28.dp))

            if (state.session == AuthSessionState.BackendUnavailable) {
                Text(
                    "Supabase is not configured for this build. Add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY to local Gradle properties.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(16.dp))
            }

            if (mode == AuthScreenMode.REGISTER) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading
                )
                Spacer(Modifier.height(12.dp))
            }

            if (mode != AuthScreenMode.UPDATE_PASSWORD) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading,
                    placeholder = { Text("you@example.com") }
                )
                Spacer(Modifier.height(12.dp))
            }

            if (mode == AuthScreenMode.LOGIN || mode == AuthScreenMode.REGISTER || mode == AuthScreenMode.UPDATE_PASSWORD) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (mode == AuthScreenMode.UPDATE_PASSWORD) "New password" else "Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading
                )
                Spacer(Modifier.height(12.dp))
            }

            if (mode == AuthScreenMode.REGISTER || mode == AuthScreenMode.UPDATE_PASSWORD) {
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("Confirm password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading
                )
                Spacer(Modifier.height(12.dp))
            }

            if (state.error != null) {
                Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
            if (state.message != null) {
                Text(state.message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }

            Button(
                onClick = {
                    when (mode) {
                        AuthScreenMode.LOGIN -> onLogin(email, password)
                        AuthScreenMode.REGISTER -> {
                            if (password != confirmPassword) {
                                // Validation is performed in the ViewModel; do not send mismatched credentials.
                                return@Button
                            }
                            onRegister(email, password, displayName)
                        }
                        AuthScreenMode.PASSWORD_RESET -> onPasswordReset(email)
                        AuthScreenMode.UPDATE_PASSWORD -> {
                            if (password != confirmPassword) return@Button
                            onUpdatePassword(password)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isLoading && state.session != AuthSessionState.BackendUnavailable
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator()
                } else {
                    Text(
                        when (mode) {
                            AuthScreenMode.LOGIN -> "Sign in"
                            AuthScreenMode.REGISTER -> "Create account"
                            AuthScreenMode.PASSWORD_RESET -> "Send reset email"
                            AuthScreenMode.UPDATE_PASSWORD -> "Update password"
                        }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            when (mode) {
                AuthScreenMode.LOGIN -> {
                    TextButton(onClick = { onModeChange(AuthScreenMode.PASSWORD_RESET) }) {
                        Text("Forgot password?")
                    }
                    TextButton(onClick = { onModeChange(AuthScreenMode.REGISTER) }) {
                        Text("Create a new account")
                    }
                    TextButton(onClick = { onResendConfirmation(email) }, enabled = email.isNotBlank() && !state.isLoading) {
                        Text("Resend confirmation email")
                    }
                }
                AuthScreenMode.REGISTER, AuthScreenMode.PASSWORD_RESET -> {
                    TextButton(onClick = { onModeChange(AuthScreenMode.LOGIN) }) {
                        Text("Back to sign in")
                    }
                }
                AuthScreenMode.UPDATE_PASSWORD -> {
                    Text("Use the password reset link sent to your email to reach this screen.")
                }
            }
        }
    }
}
