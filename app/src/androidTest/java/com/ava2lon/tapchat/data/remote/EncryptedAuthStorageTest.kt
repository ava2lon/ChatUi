package com.ava2lon.tapchat.data.remote

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedAuthStorageTest {
    @Test
    fun sessionAndPkceVerifierSurviveStorageRoundTripWithoutPlaintext() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = EncryptedAuthStorage(context)
        storage.deleteSession()
        storage.deleteCodeVerifier()

        val session = UserSession(
            accessToken = "test-access-token-never-store-plaintext",
            refreshToken = "test-refresh-token-never-store-plaintext",
            expiresIn = 3600,
            tokenType = "bearer",
            user = UserInfo(aud = "authenticated", id = "a8a8eec5-bc45-4a62-8fb4-91d2f5d9e5d1")
        )
        val verifier = "test-pkce-code-verifier"

        storage.saveSession(session)
        storage.saveCodeVerifier(verifier)

        val restored = storage.loadSession()
        assertThat(restored.accessToken).isEqualTo(session.accessToken)
        assertThat(restored.refreshToken).isEqualTo(session.refreshToken)
        assertThat(restored.user?.id).isEqualTo(session.user?.id)
        assertThat(storage.loadCodeVerifier()).isEqualTo(verifier)

        val preferences = context.getSharedPreferences("tapchat_secure_auth", Context.MODE_PRIVATE)
        val storedSession = preferences.getString("supabase_session", "")
        val storedVerifier = preferences.getString("supabase_pkce_verifier", "")
        assertThat(storedSession).isNotEmpty()
        assertThat(storedSession).doesNotContain(session.accessToken)
        assertThat(storedSession).doesNotContain(session.refreshToken)
        assertThat(storedVerifier).isNotEmpty()
        assertThat(storedVerifier).doesNotContain(verifier)

        storage.deleteSession()
        storage.deleteCodeVerifier()
        assertThat(storage.loadSessionOrNull()).isNull()
        assertThat(storage.loadCodeVerifier()).isNull()
    }
}
