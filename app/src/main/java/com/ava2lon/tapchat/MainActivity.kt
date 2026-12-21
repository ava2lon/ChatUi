package com.ava2lon.tapchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ava2lon.tapchat.data.remote.AuthRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TapChatApp()
                }
            }
        }
    }
}

@Composable
private fun TapChatApp() {
    val client = remember { SupabaseClientProvider.get() }
    val authRepository = remember(client) { AuthRepository(client) }
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isRegistering by remember { mutableStateOf(false) }
    var isSignedIn by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(client) {
        client.auth.sessionStatus.collect { status ->
            isSignedIn = status is SessionStatus.Authenticated
            isLoading = false
        }
    }

    fun runAuth(action: suspend () -> Unit, successMessage: String) {
        scope.launch {
            isLoading = true
            message = null
            try {
                action()
                message = successMessage
            } catch (error: Exception) {
                message = error.message ?: "Authentication failed. Check your connection and try again."
            } finally {
                isLoading = false
            }
        }
    }

    if (isLoading && !isSignedIn && message == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("Connecting to TapChat…")
        }
        return
    }

    if (isSignedIn) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("TapChat", fontSize = 34.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text("You're signed in. Your conversations will be stored on this device.")
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    runAuth({ authRepository.signOut() }, "Signed out.")
                },
                enabled = !isLoading
            ) {
                Text(if (isLoading) "Signing out…" else "Sign out")
            }
            message?.let { Text(it, Modifier.padding(top = 12.dp)) }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("TapChat", fontSize = 34.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(if (isRegistering) "Create your account" else "Sign in to continue",
            style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Email address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        Spacer(Modifier.height(20.dp))

        Button(
            onClick = {
                if (!SupabaseClientProvider.isConfigured) {
                    message = "TapChat is missing its Supabase configuration."
                } else if (isRegistering) {
                    runAuth(
                        { authRepository.signUp(email, password) },
                        "Registration submitted. Check your email if confirmation is required."
                    )
                } else {
                    runAuth(
                        { authRepository.signIn(email, password) },
                        "Signed in."
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading
        ) {
            Text(
                when {
                    isLoading -> "Please wait…"
                    isRegistering -> "Create account"
                    else -> "Sign in"
                }
            )
        }
        TextButton(
            onClick = {
                isRegistering = !isRegistering
                message = null
            },
            enabled = !isLoading
        ) {
            Text(if (isRegistering) "Already have an account? Sign in"
                else "New to TapChat? Create account")
        }
        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
