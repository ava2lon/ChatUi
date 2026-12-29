package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.BuildConfig

object SupabaseConfig {
    const val AUTH_SCHEME = "tapchat"
    const val AUTH_HOST = "auth-callback"
    const val AUTH_REDIRECT_URL = "$AUTH_SCHEME://$AUTH_HOST"

    val url: String = BuildConfig.SUPABASE_URL.trim()
    val publishableKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()

    fun isConfigured(): Boolean =
        url.startsWith("https://") && publishableKey.isNotBlank()
}
