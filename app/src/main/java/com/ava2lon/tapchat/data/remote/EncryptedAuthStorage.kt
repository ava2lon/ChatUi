package com.ava2lon.tapchat.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.jan.supabase.auth.CodeVerifierCache
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.exception.NoSessionFoundException
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts Supabase sessions and PKCE verifiers with an Android Keystore AES-GCM key.
 * Only ciphertext and the per-record IV are written to app-private SharedPreferences.
 */
class EncryptedAuthStorage(context: Context) : SessionManager, CodeVerifierCache {
    private val preferences: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    private val json = Json { encodeDefaults = true }

    override suspend fun saveSession(session: UserSession) = withContext(Dispatchers.IO) {
        writeEncrypted(SESSION_KEY, json.encodeToString(session))
    }

    override suspend fun loadSession(): UserSession = withContext(Dispatchers.IO) {
        val payload = readEncrypted(SESSION_KEY) ?: throw NoSessionFoundException()
        try {
            json.decodeFromString<UserSession>(payload)
        } catch (error: Exception) {
            preferences.edit().remove(SESSION_KEY).commit()
            throw NoSessionFoundException()
        }
    }

    override suspend fun deleteSession() = withContext(Dispatchers.IO) {
        preferences.edit().remove(SESSION_KEY).commit()
        Unit
    }

    override suspend fun saveCodeVerifier(codeVerifier: String) = withContext(Dispatchers.IO) {
        writeEncrypted(CODE_VERIFIER_KEY, codeVerifier)
    }

    override suspend fun loadCodeVerifier(): String? = withContext(Dispatchers.IO) {
        readEncrypted(CODE_VERIFIER_KEY)
    }

    override suspend fun deleteCodeVerifier() = withContext(Dispatchers.IO) {
        preferences.edit().remove(CODE_VERIFIER_KEY).commit()
        Unit
    }

    private fun writeEncrypted(key: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val combined = cipher.iv + ciphertext
        check(preferences.edit().putString(key, Base64.encodeToString(combined, Base64.NO_WRAP)).commit()) {
            "Unable to persist encrypted authentication state."
        }
    }

    private fun readEncrypted(key: String): String? {
        val stored = preferences.getString(key, null) ?: return null
        return try {
            val combined = Base64.decode(stored, Base64.NO_WRAP)
            require(combined.size > GCM_IV_LENGTH)
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (error: Exception) {
            preferences.edit().remove(key).commit()
            null
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFERENCES_NAME = "tapchat_secure_auth"
        const val SESSION_KEY = "supabase_session"
        const val CODE_VERIFIER_KEY = "supabase_pkce_verifier"
        const val KEY_ALIAS = "tapchat_auth_aes_gcm_v1"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_BITS = 128
    }
}
