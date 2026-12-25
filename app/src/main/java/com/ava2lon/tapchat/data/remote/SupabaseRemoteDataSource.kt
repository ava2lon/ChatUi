package com.ava2lon.tapchat.data.remote

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class SupabaseRemoteDataSource(private val config: SupabaseConfig) {
    suspend fun checkHealth(): Boolean = config.isConfigured()
    fun statusFlow(): Flow<String> = flow { emit("Configured: ${config.isConfigured()}") }
}
