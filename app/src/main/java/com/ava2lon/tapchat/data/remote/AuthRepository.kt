package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email

class AuthRepository(private val client: SupabaseClient) {
    suspend fun signIn(email: String, password: String) {
        require(email.isNotBlank()) { "Enter your email address." }
        require(password.isNotBlank()) { "Enter your password." }
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    }

    suspend fun signUp(email: String, password: String) {
        require(email.isNotBlank()) { "Enter your email address." }
        require(password.length >= 8) { "Use a password with at least 8 characters." }
        client.auth.signUpWith(Email, redirectUrl = "com.ava2lon.tapchat://login-callback") {
            this.email = email.trim()
            this.password = password
        }
    }

    suspend fun sendPasswordReset(email: String) {
        require(email.isNotBlank()) { "Enter your email address." }
        client.auth.resetPasswordForEmail(
            email = email.trim(),
            redirectUrl = "com.ava2lon.tapchat://login-callback"
        )
    }

    suspend fun updatePassword(newPassword: String) {
        require(newPassword.length >= 8) { "Use a password with at least 8 characters." }
        client.auth.updateUser {
            password = newPassword
        }
    }

    suspend fun signOut() {
        client.auth.signOut()
    }

    suspend fun currentSessionId(): String =
        client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("No authenticated session.")

    fun currentSessionIdOrNull(): String? =
        client.auth.currentSessionOrNull()?.user?.id
}
