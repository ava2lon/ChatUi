package com.ava2lon.tapchat.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Realtime is the low-latency event path. Callers must reconcile missed events
 * from PostgreSQL after reconnecting; a socket event is never the only copy.
 */
class MessageRealtimeListener(private val client: SupabaseClient) {
    suspend fun observe(
        scope: CoroutineScope,
        onInsert: suspend (PostgresAction.Insert) -> Unit
    ) {
        val channel = client.realtime.channel("tapchat:messages")
        channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }
            .onEach { action -> onInsert(action) }
            .launchIn(scope)

        channel.subscribe()
    }
}
