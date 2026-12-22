package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage

object SupabaseClientProvider {
    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() &&
            BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotBlank()

    @Volatile
    private var instance: SupabaseClient? = null

    fun get(): SupabaseClient = instance ?: synchronized(this) {
        instance ?: createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL.ifBlank { "https://not-configured.supabase.co" },
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY.ifBlank { "sb_publishable_not_configured" }
        ) {
            install(Auth) {
                scheme = "com.ava2lon.tapchat"
                host = "login-callback"
                autoLoadFromStorage = true
                alwaysAutoRefresh = true
            }
            install(Postgrest)
            install(Realtime)
            install(Storage)
        }.also { instance = it }
    }
}
