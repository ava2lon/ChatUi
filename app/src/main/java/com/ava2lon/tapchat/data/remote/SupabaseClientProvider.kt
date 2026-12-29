package com.ava2lon.tapchat.data.remote

import android.content.Context
import com.ava2lon.tapchat.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Lazily constructs one Supabase client. Missing build configuration is surfaced to callers
 * as an unavailable backend rather than crashing application startup.
 */
@Singleton
class SupabaseClientProvider @Inject constructor(
    @ApplicationContext context: Context
) {
    private val authStorage = EncryptedAuthStorage(context)

    val client: SupabaseClient? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        if (!SupabaseConfig.isConfigured()) {
            null
        } else {
            createSupabaseClient(
                supabaseUrl = BuildConfig.SUPABASE_URL.trim(),
                supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()
            ) {
                install(Auth) {
                    flowType = FlowType.PKCE
                    scheme = SupabaseConfig.AUTH_SCHEME
                    host = SupabaseConfig.AUTH_HOST
                    sessionManager = authStorage
                    codeVerifierCache = authStorage
                }
                install(Postgrest)
                install(Storage)
                install(Realtime) { reconnectDelay = 5.seconds; rejoinDelay = 2.seconds; maxAttempts = 10; disconnectOnSessionLoss = true }
                install(Functions)
            }
        }
    }
}
