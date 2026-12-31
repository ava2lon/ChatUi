package com.ava2lon.tapchat.calling.notifications

import com.ava2lon.tapchat.BuildConfig
import com.ava2lon.tapchat.calling.data.remote.CallDeviceIdProvider
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.di.ApplicationScope
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Registers the current FCM token whenever an authenticated session becomes available.
 *
 * FCM may issue a token before the user signs in. A one-shot registration during
 * Application.onCreate() can therefore silently lose the token; observing auth state
 * ensures registration is retried after sign-in as well as after token rotation.
 */
@Singleton
class PushTokenRegistrationCoordinator @Inject constructor(
    private val provider: SupabaseClientProvider,
    private val deviceIdProvider: CallDeviceIdProvider,
    private val authRepository: AuthRepository,
    @ApplicationScope private val scope: CoroutineScope
) {
    private var authJob: Job? = null

    fun start() {
        if (authJob?.isActive == true) return
        authJob = scope.launch {
            authRepository.observeSession().collect { session ->
                if (session is AuthSessionState.SignedIn) refresh()
            }
        }
    }

    fun refresh() {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        runCatching { FirebaseMessaging.getInstance().token }
            .getOrNull()
            ?.addOnSuccessListener(::register)
    }

    fun register(token: String) {
        if (!BuildConfig.FIREBASE_CONFIGURED || token.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val client = provider.client ?: return@launch
            if (client.auth.currentSessionOrNull() == null) return@launch
            try {
                client.functions.invoke(
                    function = "tapchat-register-push-token",
                    body = buildJsonObject {
                        put("action", "register")
                        put("device_id", deviceIdProvider.getOrCreate().toString())
                        put("fcm_token", token)
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Registration is retried on the next auth-state or FCM-token event.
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
