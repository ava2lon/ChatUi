package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.BuildConfig

object SupabaseConfig {
    val url: String = BuildConfig.SUPABASE_URL
    val publishableKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    fun isConfigured(): Boolean =
        url.startsWith("https://") && publishableKey.isNotBlank()
}
