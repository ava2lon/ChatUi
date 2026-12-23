package com.ava2lon.tapchat.ui.screens

import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.ui.text.input.*

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.runtime.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.viewmodel.AuthViewModel
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.components.ErrorState

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onAuthenticated: (accountId: String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isSignUp by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var isLoading by remember { mutableStateOf(false) }
    if (state is AuthViewModel.AuthUiState.Loading) isLoading = true
    if (state is AuthViewModel.AuthUiState.Error) error = state.message
    if (state is AuthViewModel.AuthUiState.Message) message = state.message
    if (state is AuthViewModel.AuthUiState.SignedIn) {
        onAuthenticated(state.accountId)
    }

    val actionLabel = if (isSignUp) "Create account" else "Sign in"
    val toggleLabel = if (isSignUp) "Already have an account? Sign in" else "Don't have an account? Sign up"

    Surface(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(60.dp).background(Brand, TapChatShape.Full)
            ) {
                Icon(imageVector = Icons.Default.Chat, contentDescription = null, tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(30.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(text = "TapChat", style = TapChatType.displaySmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Text(text = "Messaging that feels like home.", style = TapChatType.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))

            Column(
                modifier = Modifier.fillMaxWidth().width(360.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (error != null) {
                    ErrorChip(message = error!!)
                    Spacer(Modifier.height(12.dp))
                }
                if (message != null) {
                    InfoChip(message = message!!)
                    Spacer(Modifier.height(12.dp))
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Email address") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.EmailAddress),
                    singleLine = true,
                    leadingIcon = { Icon(imageVector = Icons.Default.Email, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Password") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.VisiblePassword),
                    singleLine = true,
                    leadingIcon = { Icon(imageVector = Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    visualTransformation = PasswordVisualTransformation.default
                )
                Spacer(Modifier.height(12.dp))
                if (isSignUp) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Confirm password") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.VisiblePassword),
                        singleLine = true,
                        leadingIcon = { Icon(imageVector = Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        visualTransformation = PasswordVisualTransformation.default
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Button(
                    onClick = {
                        if (isSignUp) {
                            viewModel.signUp(email, password)
                        } else {
                            viewModel.signIn(email, password)
                        }
                    },
                    enabled = email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isLoading) "Signing in..." else actionLabel)
                }
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = {
                        error = null
                        message = null
                        viewModel.sendPasswordReset(email)
                    }
                ) {
                    Text("Forgot password?", style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(20.dp))
                TextButton(
                    onClick = { isSignUp = !isSignUp }
                ) {
                    Text(toggleLabel, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ErrorChip(message: String) {
    androidx.compose.material3.Row(
        modifier = androidx.compose.foundation.layout.Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = androidx.compose.foundation.layout.Modifier.width(8.dp))
        Text(
            text = message,
            style = TapChatType.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun InfoChip(message: String) {
    androidx.compose.material3.Row(
        modifier = androidx.compose.foundation.layout.Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = androidx.compose.foundation.layout.Modifier.width(8.dp))
        Text(
            text = message,
            style = TapChatType.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}
