package com.ava2lon.tapchat.data.remote

import android.content.Context
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.Serializable

/**
 * Registers this installation's FCM token under the authenticated Supabase user.
 * The device identifier is random, app-scoped, and contains no hardware identity.
 */
class PushTokenRepository(
    private val client: SupabaseClient,
    context: Context
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun deviceId(): String {
        val existing = preferences.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        return UUID.randomUUID().toString().also {
            preferences.edit().putString(KEY_DEVICE_ID, it).apply()
        }
    }

    fun cacheToken(token: String) {
        if (token.isNotBlank()) {
            preferences.edit().putString(KEY_FCM_TOKEN, token).apply()
        }
    }

    fun cachedToken(): String? = preferences.getString(KEY_FCM_TOKEN, null)

    suspend fun register(accountId: String, token: String) {
        require(token.isNotBlank()) { "Firebase returned an empty push token." }
        val signedInUserId = client.auth.currentSessionOrNull()?.user?.id
            ?: throw IllegalStateException("Sign in before registering push notifications.")
        require(signedInUserId == accountId) {
            "Signed-in account changed; refusing to register a push token for another account."
        }
        client.from("device_push_tokens").upsert(
            DevicePushTokenUpsert(
                userId = accountId,
                deviceId = deviceId(),
                fcmToken = token,
                platform = "android",
                updatedAt = Instant.now().toString()
            )
        ) {
            onConflict = "user_id,device_id"
        }
        cacheToken(token)
    }

    suspend fun unregister(accountId: String) {
        val signedInUserId = client.auth.currentSessionOrNull()?.user?.id
            ?: return
        require(signedInUserId == accountId) {
            "Signed-in account changed; refusing to remove another account's push token."
        }
        client.from("device_push_tokens").delete {
            filter {
                eq("user_id", accountId)
                eq("device_id", deviceId())
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "tapchat_push"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_FCM_TOKEN = "fcm_token"
    }
}

@Serializable
private data class DevicePushTokenUpsert(
    @kotlinx.serialization.SerialName("user_id") val userId: String,
    @kotlinx.serialization.SerialName("device_id") val deviceId: String,
    @kotlinx.serialization.SerialName("fcm_token") val fcmToken: String,
    val platform: String,
    @kotlinx.serialization.SerialName("updated_at") val updatedAt: String
)
