package com.ava2lon.tapchat.data.remote

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Phase 1 integration boundary only. No network calls are made until the
 * authenticated Supabase client and repository implementation are introduced.
 */
class SupabaseRemoteDataSource {
    fun statusFlow(): Flow<String> = flow {
        emit(if (SupabaseConfig.isConfigured()) "Supabase configuration present" else "Supabase not configured")
    }
}
