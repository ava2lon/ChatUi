package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.BuildConfig

object SupabaseConfig {
    val url: String = BuildConfig.SUPABASE_URL
    val anonKey: String = BuildConfig.SUPABASE_ANON_KEY

    fun isConfigured(): Boolean =
        url.isNotEmpty() && url != "https://placeholder.supabase.co" &&
        anonKey.isNotEmpty() && anonKey != "placeholder-anon-key"
}
