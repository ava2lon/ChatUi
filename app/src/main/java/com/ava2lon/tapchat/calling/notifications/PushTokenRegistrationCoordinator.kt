package com.ava2lon.tapchat.calling.notifications

import com.ava2lon.tapchat.BuildConfig
import com.ava2lon.tapchat.calling.data.remote.CallDeviceIdProvider
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Singleton
class PushTokenRegistrationCoordinator @Inject constructor(
    private val provider: SupabaseClientProvider,
    private val deviceIdProvider: CallDeviceIdProvider
) {
    fun refresh() {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        val client = provider.client ?: return
        if (client.auth.currentSessionOrNull() == null) return
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                register(token)
            }
    }

    fun register(token: String) {
        if (!BuildConfig.FIREBASE_CONFIGURED || token.isBlank()) return
        val client = provider.client ?: return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            if (client.auth.currentSessionOrNull() == null) return@launch
            runCatching {
                client.functions.invoke(
                    function = "tapchat-register-push-token",
                    body = buildJsonObject {
                        put("action", "register")
                        put("device_id", deviceIdProvider.getOrCreate().toString())
                        put("fcm_token", token)
                    }
                )
            }
        }
    }

    suspend fun unregisterCurrentDevice() {
        val client = provider.client ?: return
        if (client.auth.currentSessionOrNull() == null) return
        client.functions.invoke(
            function = "tapchat-register-push-token",
            body = buildJsonObject {
                put("action", "unregister")
                put("device_id", deviceIdProvider.getOrCreate().toString())
            }
        )
    }
}
